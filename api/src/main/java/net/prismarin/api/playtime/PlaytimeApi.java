package net.prismarin.api.playtime;

import java.util.Optional;

public final class PlaytimeApi {

    private static volatile PlaytimeService service;

    private PlaytimeApi() {
        throw new AssertionError();
    }

    public static Optional<PlaytimeService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(PlaytimeService playtime) {
        service = playtime;
    }

    public static void unregister() {
        service = null;
    }
}
