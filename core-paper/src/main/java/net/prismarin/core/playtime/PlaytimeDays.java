// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.shared.storage.DocumentStore;

public final class PlaytimeDays {

    public static final String COLLECTION = "playtime-days";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public record Day(String day, long played, long afk, long streak, long active, long notified, String warned,
                      String kicked, boolean keys) {

        public static final Day NONE = new Day("", 0L, 0L, 0L, 0L, 0L, "", "", false);

        public Day {
            day = day == null ? "" : day;
            played = Math.max(0L, played);
            afk = Math.max(0L, afk);
            warned = warned == null ? "" : warned;
            kicked = kicked == null ? "" : kicked;
        }

        public long played(String today) {
            return today.equals(day) ? played : 0L;
        }

        public long afk(String today) {
            return today.equals(day) ? afk : 0L;
        }
    }

    public record Write(String day, long played, long afk, long streak, long active, boolean keys) {
    }

    private static final class Stored {

        String player;
        String day;
        long played;
        long afk;
        long streak;
        long active;
        long notified;
        String warned;
        String kicked;
        boolean keys;

        Day view() {
            return new Day(day, played, afk, streak, active, notified, warned, kicked, keys);
        }
    }

    private final DocumentStore documents;

    public PlaytimeDays(DocumentStore documents) {
        this.documents = Objects.requireNonNull(documents, "documents");
    }

    public Day load(UUID player) {
        Objects.requireNonNull(player, "player");
        return decode(documents.find(COLLECTION, player.toString()).orElse(null), player).view();
    }

    public Day add(UUID player, Write write) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(write, "write");
        return change(player, stored -> {
            if (!write.day().equals(stored.day)) {
                stored.day = write.day();
                stored.played = 0L;
                stored.afk = 0L;
            }
            stored.played += Math.max(0L, write.played());
            stored.afk += Math.max(0L, write.afk());
            if (write.streak() > 0L) {
                if (write.streak() != stored.streak) {
                    stored.notified = 0L;
                }
                stored.streak = write.streak();
            }
            stored.active = Math.max(stored.active, write.active());
            stored.keys |= write.keys();
            return true;
        });
    }

    public void notified(UUID player, long streak, long minutes) {
        change(player, stored -> {
            if (stored.streak != streak || stored.notified >= minutes) {
                return false;
            }
            stored.notified = minutes;
            return true;
        });
    }

    public void warned(UUID player, String key) {
        change(player, stored -> {
            if (key.equals(stored.warned)) {
                return false;
            }
            stored.warned = key;
            return true;
        });
    }

    public void kicked(UUID player, String key) {
        change(player, stored -> {
            if (key.equals(stored.kicked)) {
                return false;
            }
            stored.kicked = key;
            return true;
        });
    }

    public void keys(UUID player) {
        change(player, stored -> {
            if (stored.keys) {
                return false;
            }
            stored.keys = true;
            return true;
        });
    }

    private Day change(UUID player, Predicate<Stored> change) {
        Objects.requireNonNull(player, "player");
        AtomicReference<Day> result = new AtomicReference<>(Day.NONE);
        UnaryOperator<String> update = current -> {
            Stored stored = decode(current, player);
            boolean changed = change.test(stored);
            result.set(stored.view());
            return changed ? GSON.toJson(stored) : null;
        };
        documents.update(COLLECTION, player.toString(), update);
        return result.get();
    }

    private static Stored decode(String json, UUID player) {
        Stored stored = null;
        if (json != null && !json.isBlank()) {
            try {
                stored = GSON.fromJson(json, Stored.class);
            } catch (JsonParseException e) {
                stored = null;
            }
        }
        if (stored == null) {
            stored = new Stored();
        }
        stored.player = player.toString();
        stored.day = stored.day == null ? "" : stored.day;
        stored.warned = stored.warned == null ? "" : stored.warned;
        stored.kicked = stored.kicked == null ? "" : stored.kicked;
        return stored;
    }
}
