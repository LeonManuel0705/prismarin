// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import net.prismarin.shared.storage.DocumentStore;

public final class AltStore {

    static final String ACCOUNTS = "alt-accounts";
    static final String ADDRESSES = "alt-addresses";

    private static final int LOCKS = 64;

    public record Link(UUID uuid, String name, long firstSeen, long lastSeen, int sharedAddresses) {
    }

    record Seen(String hash, long first, long last) {
    }

    record Account(String uuid, String name, long first, long last, List<Seen> addresses) {

        Account {
            addresses = addresses == null ? List.of() : List.copyOf(addresses);
        }
    }

    record Member(String uuid, String name, long first, long last) {
    }

    record Address(String hash, List<Member> accounts) {

        Address {
            accounts = accounts == null ? List.of() : List.copyOf(accounts);
        }
    }

    private final DocumentStore documents;
    private final Clock clock;
    private final int maxAddresses;
    private final int sharedLimit;
    private final long retentionMillis;
    private final Gson gson = new Gson();
    private final ReentrantLock[] locks = new ReentrantLock[LOCKS];

    public AltStore(DocumentStore documents, Clock clock, int maxAddresses, int sharedLimit, long retentionMillis) {
        this.documents = Objects.requireNonNull(documents, "documents");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.maxAddresses = Math.max(1, maxAddresses);
        this.sharedLimit = Math.max(1, sharedLimit);
        this.retentionMillis = Math.max(1L, retentionMillis);
        for (int index = 0; index < LOCKS; index++) {
            locks[index] = new ReentrantLock();
        }
    }

    public void record(UUID player, String name, String addressHash) {
        Objects.requireNonNull(player, "player");
        if (addressHash == null || addressHash.isBlank()) {
            return;
        }
        long now = clock.millis();
        String id = player.toString();
        String cleanName = name == null ? "" : name;
        ReentrantLock accountLock = lock(ACCOUNTS + id);
        accountLock.lock();
        try {
            documents.update(ACCOUNTS, id, json -> gson.toJson(seen(parsed(json, Account.class), id, cleanName,
                    addressHash, now)));
        } finally {
            accountLock.unlock();
        }
        ReentrantLock addressLock = lock(ADDRESSES + addressHash);
        addressLock.lock();
        try {
            documents.update(ADDRESSES, addressHash, json -> gson.toJson(joined(parsed(json, Address.class),
                    addressHash, id, cleanName, now)));
        } finally {
            addressLock.unlock();
        }
    }

    private Account seen(Optional<Account> stored, String id, String cleanName, String addressHash, long now) {
        List<Seen> addresses = new ArrayList<>();
        long first = stored.map(Account::first).orElse(now);
        boolean found = false;
        for (Seen seen : stored.map(Account::addresses).orElse(List.of())) {
            if (seen.hash().equals(addressHash)) {
                addresses.add(new Seen(seen.hash(), seen.first(), now));
                found = true;
            } else if (fresh(seen.last(), now)) {
                addresses.add(seen);
            }
        }
        if (!found) {
            addresses.add(new Seen(addressHash, now, now));
        }
        addresses.sort(Comparator.comparingLong(Seen::last).reversed());
        List<Seen> kept = addresses.subList(0, Math.min(maxAddresses, addresses.size()));
        return new Account(id, cleanName, first, now, kept);
    }

    private Address joined(Optional<Address> stored, String addressHash, String id, String cleanName, long now) {
        List<Member> members = new ArrayList<>();
        boolean found = false;
        for (Member member : stored.map(Address::accounts).orElse(List.of())) {
            if (member.uuid().equals(id)) {
                members.add(new Member(id, cleanName, member.first(), now));
                found = true;
            } else if (fresh(member.last(), now)) {
                members.add(member);
            }
        }
        if (!found) {
            members.add(new Member(id, cleanName, now, now));
        }
        members.sort(Comparator.comparingLong(Member::last).reversed());
        List<Member> kept = members.subList(0, Math.min(sharedLimit + 1, members.size()));
        return new Address(addressHash, kept);
    }

    public List<Link> alts(UUID player) {
        long now = clock.millis();
        String id = player.toString();
        Optional<Account> account = account(id);
        if (account.isEmpty()) {
            return List.of();
        }
        Map<String, long[]> found = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (Seen seen : account.get().addresses()) {
            if (!fresh(seen.last(), now)) {
                continue;
            }
            Optional<Address> address = address(seen.hash());
            if (address.isEmpty()) {
                continue;
            }
            List<Member> members = address.get().accounts().stream().filter(member -> fresh(member.last(), now))
                    .toList();
            if (members.size() > sharedLimit) {
                continue;
            }
            for (Member member : members) {
                if (member.uuid().equals(id)) {
                    continue;
                }
                long[] values = found.computeIfAbsent(member.uuid(), ignored -> new long[]{Long.MAX_VALUE, 0L, 0L});
                values[0] = Math.min(values[0], member.first());
                values[1] = Math.max(values[1], member.last());
                values[2]++;
                names.putIfAbsent(member.uuid(), member.name());
            }
        }
        List<Link> links = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : found.entrySet()) {
            UUID uuid;
            try {
                uuid = UUID.fromString(entry.getKey());
            } catch (IllegalArgumentException e) {
                continue;
            }
            long[] values = entry.getValue();
            Optional<Account> other = account(entry.getKey());
            String name = other.map(Account::name).filter(value -> !value.isBlank())
                    .orElse(names.getOrDefault(entry.getKey(), ""));
            links.add(new Link(uuid, name, other.map(Account::first).orElse(values[0]),
                    Math.max(values[1], other.map(Account::last).orElse(0L)), (int) values[2]));
        }
        links.sort(Comparator.comparingLong(Link::lastSeen).reversed());
        return List.copyOf(links);
    }

    public int prune() {
        long now = clock.millis();
        int removed = 0;
        for (Map.Entry<String, String> entry : documents.entries(ACCOUNTS).entrySet()) {
            if (stale(parsed(entry.getValue(), Account.class), now)
                    && documents.deleteIf(ACCOUNTS, entry.getKey(),
                            json -> stale(parsed(json, Account.class), now))) {
                removed++;
            } else if (parsed(entry.getValue(), Account.class)
                    .filter(account -> account.addresses().size() > fresh(account, now).size()).isPresent()) {
                documents.update(ACCOUNTS, entry.getKey(), json -> parsed(json, Account.class)
                        .map(account -> gson.toJson(new Account(account.uuid(), account.name(), account.first(),
                                account.last(), fresh(account, now)))).orElse(null));
            }
        }
        for (Map.Entry<String, String> entry : documents.entries(ADDRESSES).entrySet()) {
            Optional<Address> listed = parsed(entry.getValue(), Address.class);
            if (listed.filter(address -> fresh(address, now).isEmpty()).isPresent()
                    && documents.deleteIf(ADDRESSES, entry.getKey(), json -> parsed(json, Address.class)
                            .filter(address -> fresh(address, now).isEmpty()).isPresent())) {
                removed++;
            } else if (listed.filter(address -> address.accounts().size() > fresh(address, now).size()).isPresent()) {
                documents.update(ADDRESSES, entry.getKey(), json -> parsed(json, Address.class)
                        .map(address -> gson.toJson(new Address(address.hash(), fresh(address, now)))).orElse(null));
            }
        }
        return removed;
    }

    private boolean stale(Optional<Account> account, long now) {
        return account.filter(found -> fresh(found, now).isEmpty() || !fresh(found.last(), now)).isPresent();
    }

    private List<Seen> fresh(Account account, long now) {
        return account.addresses().stream().filter(seen -> fresh(seen.last(), now)).toList();
    }

    private List<Member> fresh(Address address, long now) {
        return address.accounts().stream().filter(member -> fresh(member.last(), now)).toList();
    }

    private boolean fresh(long last, long now) {
        return now - last <= retentionMillis;
    }

    private Optional<Account> account(String id) {
        return documents.find(ACCOUNTS, id).flatMap(json -> parse(json, Account.class));
    }

    private Optional<Address> address(String hash) {
        return documents.find(ADDRESSES, hash).flatMap(json -> parse(json, Address.class));
    }

    private <T> Optional<T> parsed(String json, Class<T> type) {
        return json == null ? Optional.empty() : parse(json, type);
    }

    private <T> Optional<T> parse(String json, Class<T> type) {
        try {
            return Optional.ofNullable(gson.fromJson(json, type));
        } catch (JsonSyntaxException e) {
            return Optional.empty();
        }
    }

    private ReentrantLock lock(String key) {
        return locks[Math.floorMod(key.hashCode(), LOCKS)];
    }
}
