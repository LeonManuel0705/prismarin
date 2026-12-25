// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.velocity.discord.DiscordService;
import net.prismarin.velocity.discord.ServerObservation;

public final class AlertMonitor implements Runnable {

    public static final String PERMISSION = "prismarin.staff.alerts";

    private final AdminContext context;
    private final DiscordService discord;
    private final Map<String, Boolean> online = new HashMap<>();
    private final Map<String, Boolean> lagging = new HashMap<>();
    private final Map<String, Instant> looks = new HashMap<>();

    public AlertMonitor(AdminContext context, DiscordService discord) {
        this.context = context;
        this.discord = discord;
    }

    @Override
    public void run() {
        Duration window = window(context.settings().alertIntervalSeconds());
        context.status().refresh().thenAccept(statuses -> {
            synchronized (this) {
                for (ServerStatus status : statuses) {
                    Boolean before = online.put(status.name(), status.online());
                    boolean onlineChanged = before != null && before != status.online();
                    if (onlineChanged) {
                        String key = status.online() ? "alerts.server-up" : "alerts.server-down";
                        context.notifyStaff(PERMISSION, key, Placeholder.unparsed("server", status.name()));
                    }
                    boolean lag = status.online() && status.prismarin() && status.tps() < context.settings().lowTps();
                    boolean lagChanged = lag != Boolean.TRUE.equals(lagging.put(status.name(), lag));
                    if (lag && lagChanged) {
                        context.notifyStaff(PERMISSION, "alerts.low-tps", Placeholder.unparsed("server", status.name()),
                                Placeholder.unparsed("tps", String.format(Locale.ROOT, "%.1f", status.tps())));
                    }
                    discord.observe(new ServerObservation(status.name(), status.online(), onlineChanged, lag,
                            lagChanged, status.tps(), status.updatedAt(), looks.put(status.name(), status.updatedAt()),
                            window));
                }
            }
        });
    }

    // Longer than one interval, so that the look of every other proxy falls into it, and shorter than two, so that
    // the next outage does not.
    static Duration window(int intervalSeconds) {
        return Duration.ofMillis(Math.max(intervalSeconds * 1_500L, (intervalSeconds + 3) * 1_000L));
    }
}
