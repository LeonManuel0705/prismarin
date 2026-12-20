package net.prismarin.api.home;

import java.util.Optional;

public final class HomeApi {

    private static volatile HomeService service;

    private HomeApi() {
        throw new AssertionError();
    }

    public static Optional<HomeService> service() {
        return Optional.ofNullable(service);
    }

    public static void register(HomeService homes) {
        service = homes;
    }

    public static void unregister() {
        service = null;
    }
}
