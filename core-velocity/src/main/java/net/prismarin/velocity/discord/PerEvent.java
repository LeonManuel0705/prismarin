package net.prismarin.velocity.discord;

import java.util.Map;

record PerEvent<T>(T common, Map<DiscordEvent, T> single) {

    PerEvent {
        single = Map.copyOf(single);
    }

    static <T> PerEvent<T> always(T common) {
        return new PerEvent<>(common, Map.of());
    }

    T of(DiscordEvent event) {
        return single.getOrDefault(event, common);
    }
}
