package net.prismarin.core.playtime;

import java.util.UUID;
import java.util.function.BiFunction;
import net.prismarin.api.playtime.Playtime;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.playtime.PlaytimeSession;

public final class PlaytimePlaceholders {

    public static final String PLAYTIME = "playtime";
    public static final String SECONDS = "playtime_seconds";
    public static final String SESSION = "playtime_session";
    public static final String AFK = "afk";

    private final PlaytimeService playtime;
    private final BiFunction<UUID, Long, String> readable;

    public PlaytimePlaceholders(PlaytimeService playtime, BiFunction<UUID, Long, String> readable) {
        this.playtime = playtime;
        this.readable = readable;
    }

    public static boolean candidate(String key) {
        return PLAYTIME.equals(key) || SECONDS.equals(key) || SESSION.equals(key) || AFK.equals(key);
    }

    public String resolve(UUID player, String key) {
        return switch (key) {
            case PLAYTIME -> readable.apply(player, total(player));
            case SECONDS -> Long.toString(total(player));
            case SESSION -> readable.apply(player, session(player));
            case AFK -> String.valueOf(player != null && playtime.afk(player));
            default -> null;
        };
    }

    private long total(UUID player) {
        return player == null ? 0L : playtime.cached(player).map(Playtime::total).orElse(0L);
    }

    private long session(UUID player) {
        return player == null ? 0L : playtime.session(player).map(PlaytimeSession::playedSeconds).orElse(0L);
    }
}
