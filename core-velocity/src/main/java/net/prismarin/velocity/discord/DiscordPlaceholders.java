package net.prismarin.velocity.discord;

import java.util.Set;

final class DiscordPlaceholders {

    static final Set<String> MAINTENANCE = Set.of("target", "reason", "kind", "staff", "start", "start_relative",
            "end", "end_relative", "time");
    static final Set<String> SERVER = Set.of("server", "target", "time");
    static final Set<String> LAG = Set.of("server", "target", "tps", "time");
    static final Set<String> REPORT = Set.of("id", "count", "reporter", "target", "server", "reason", "context",
            "chat", "urgent", "time");

    private DiscordPlaceholders() {
        throw new AssertionError();
    }
}
