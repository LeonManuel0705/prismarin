// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.proxy.Player;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import net.prismarin.shared.moderation.PunishmentBus;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.storage.DocumentStore;

public final class NickDirectory {

    private static final String CLAIMS = "nick-claims";
    private static final long CACHE_MILLIS = 5_000L;

    private record Claim(UUID owner, String name) {
    }

    private final DocumentStore documents;
    private final ReportedNicks reported;
    private final boolean shared;
    private volatile Map<UUID, Claim> byOwner = Map.of();
    private volatile Map<String, Claim> byName = Map.of();
    private volatile long loadedAt;
    private volatile long answeredAt;

    public NickDirectory(DocumentStore documents) {
        this(documents, new ReportedNicks(), true);
    }

    // With LOCAL and SQLITE the game servers keep the nick claims in a storage of their own, so the proxy only knows
    // a nick from what the server of the player reports.
    NickDirectory(DocumentStore documents, ReportedNicks reported, boolean shared) {
        this.documents = documents;
        this.reported = reported;
        this.shared = shared;
    }

    public static NickDirectory of(CoreServices services, ModerationChannel channel) {
        return new NickDirectory(services.documents(), channel.nicks(),
                PunishmentBus.sharedStorage(services.config().storageMode()));
    }

    public Optional<UUID> ownerOf(String nick) {
        Optional<UUID> online = reported.ownerOf(nick);
        if (online.isPresent()) {
            return online;
        }
        refresh();
        return Optional.ofNullable(byName.get(nick.toLowerCase(Locale.ROOT))).map(Claim::owner);
    }

    public Optional<String> shownNick(Player player) {
        return shownNick(player.getUniqueId());
    }

    public Optional<String> shownNick(UUID owner) {
        Optional<String> online = reported.nickOf(owner);
        if (online.isPresent()) {
            return online;
        }
        refresh();
        return Optional.ofNullable(byOwner.get(owner)).map(Claim::name);
    }

    public String shownName(Player player) {
        return shownNick(player).orElse(player.getUsername());
    }

    boolean surelyWithoutNick(UUID owner, Duration limit, Executor executor) {
        if (reported.nickOf(owner).isPresent() || !shared && !reported.withoutNick(owner)) {
            return false;
        }
        long oldest = System.currentTimeMillis() - CACHE_MILLIS;
        if (answeredAt <= oldest) {
            CompletableFuture.runAsync(this::refresh, executor)
                    .completeOnTimeout(null, limit.toMillis(), TimeUnit.MILLISECONDS).join();
        }
        return answeredAt > oldest && !byOwner.containsKey(owner);
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        if (now - loadedAt < CACHE_MILLIS) {
            return;
        }
        loadedAt = now;
        Map<UUID, Claim> owners = new HashMap<>();
        Map<String, Claim> names = new HashMap<>();
        try {
            for (String json : documents.findAll(CLAIMS)) {
                JsonObject object = JsonParser.parseString(json).getAsJsonObject();
                if (!object.has("uuid") || !object.has("name")) {
                    continue;
                }
                Claim claim = new Claim(UUID.fromString(object.get("uuid").getAsString()),
                        object.get("name").getAsString());
                owners.put(claim.owner(), claim);
                names.put(claim.name().toLowerCase(Locale.ROOT), claim);
            }
        } catch (RuntimeException e) {
            return;
        }
        byOwner = Map.copyOf(owners);
        byName = Map.copyOf(names);
        answeredAt = now;
    }
}
