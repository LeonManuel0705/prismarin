// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.social.Clan;
import net.prismarin.shared.messaging.RedisMessageBus;
import net.prismarin.shared.social.ClanCodec;
import net.prismarin.shared.storage.DocumentStore;

public final class ClanStore {

    public static final String COLLECTION = "clans";
    public static final String CHANNEL = "prismarin:clans";

    private final DocumentStore documents;
    private final MessageBus bus;
    private final String origin = UUID.randomUUID().toString();

    public ClanStore(DocumentStore documents, MessageBus bus) {
        this.documents = documents;
        this.bus = bus;
    }

    public List<Clan> loadAll() {
        List<Clan> clans = new ArrayList<>();
        for (String json : documents.findAll(COLLECTION)) {
            parse(json).ifPresent(clans::add);
        }
        return clans;
    }

    public Optional<Clan> load(UUID id) {
        return documents.find(COLLECTION, id.toString()).flatMap(ClanStore::parse);
    }

    public List<Clan> conflicts(String name, String tag) {
        List<Clan> found = new ArrayList<>();
        for (String field : List.of(ClanCodec.NAME_KEY, ClanCodec.TAG_KEY)) {
            for (String value : List.of(ClanCodec.key(name), ClanCodec.key(tag))) {
                for (String json : documents.findBy(COLLECTION, field, value)) {
                    parse(json).filter(clan -> found.stream().noneMatch(known -> known.id().equals(clan.id())))
                            .ifPresent(found::add);
                }
            }
        }
        return found;
    }

    // known is the clan as this proxy last saw it in the storage, null when it was never there.
    public Optional<Clan> change(Clan known, Clan clan) {
        Optional<Clan> stored = documents.update(COLLECTION, clan.id().toString(), json -> next(json, known, clan))
                .flatMap(ClanStore::parse);
        announce(clan.id());
        return stored;
    }

    private static String next(String json, Clan known, Clan clan) {
        if (json == null && known != null) {
            return null;
        }
        Clan stored = json == null || known == null ? null : parse(json).orElse(null);
        return ClanCodec.encode(stored == null ? clan : ClanMerge.onto(stored, known, clan), false).toString();
    }

    public Optional<Clan> disband(UUID id, UUID leader) {
        boolean gone = documents.deleteIf(COLLECTION, id.toString(), json -> leader == null
                || parse(json).map(stored -> stored.isLeader(leader)).orElse(true));
        announce(id);
        return gone ? Optional.empty() : load(id);
    }

    public void listen(Consumer<UUID> changed, Runnable missed) {
        if (bus == null) {
            return;
        }
        bus.subscribe(CHANNEL, message -> {
            try {
                JsonObject payload = JsonParser.parseString(message.payloadJson()).getAsJsonObject();
                JsonElement sender = payload.get("origin");
                if (sender != null && origin.equals(sender.getAsString())) {
                    return;
                }
                changed.accept(UUID.fromString(payload.get("clan").getAsString()));
            } catch (RuntimeException ignored) {
                return;
            }
        });
        if (bus instanceof RedisMessageBus redis) {
            redis.onResubscribe(CHANNEL, missed);
        }
    }

    private void announce(UUID id) {
        if (bus == null) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("clan", id.toString());
        payload.addProperty("origin", origin);
        try {
            bus.publish(CHANNEL, payload.toString());
        } catch (RuntimeException ignored) {
            return;
        }
    }

    static Optional<Clan> parse(String json) {
        try {
            return ClanCodec.decode(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
