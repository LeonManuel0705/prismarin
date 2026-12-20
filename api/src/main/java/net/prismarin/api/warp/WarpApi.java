package net.prismarin.api.warp;

import java.util.Optional;

public final class WarpApi {

    private static volatile WarpService service;

    private WarpApi() {
        throw new AssertionError();
    }

    public static Optional<WarpService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(WarpService warps) {
        service = warps;
    }

    public static void unregister() {
        service = null;
    }
}
