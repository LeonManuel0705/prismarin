// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.prismarin.shared.admin.Report;
import net.prismarin.shared.text.LegacyColors;

final class DiscordValues {

    private static final Value NOTHING = new Value("", false);
    private static final int MAX_CHAT = 1_400;
    private static final Duration CLOCK_ONLY = Duration.ofHours(24);

    record Value(String text, boolean typed) {
    }

    private final Map<String, Value> values = new HashMap<>();

    Value get(String name) {
        return values.getOrDefault(name, NOTHING);
    }

    DiscordValues plain(String name, String text) {
        values.put(name, new Value(text, false));
        return this;
    }

    DiscordValues typed(String name, String text) {
        values.put(name, new Value(text == null ? "" : DiscordText.withoutControls(text), true));
        return this;
    }

    static DiscordValues server(ServerObservation observation) {
        return new DiscordValues()
                .typed("server", observation.server())
                .typed("target", observation.server())
                .plain("tps", String.format(Locale.ROOT, "%.1f", observation.tps()))
                .plain("time", time(observation.at(), observation.at()));
    }

    static DiscordValues report(Report report, String reporter, String reason, boolean urgent, Instant now) {
        return new DiscordValues()
                .plain("urgent", urgent ? "URGENT " : "")
                .typed("id", report.id())
                .plain("count", String.valueOf(report.reporters()))
                .typed("reporter", reporter)
                .typed("target", report.targetName())
                .typed("server", report.server())
                .typed("reason", reason)
                .typed("context", report.context())
                .typed("chat", chat(report.chat()))
                .plain("time", time(now, now));
    }

    static DiscordValues maintenance(MaintenanceNotice notice, String target) {
        Instant start = notice.phase() == MaintenanceNotice.Phase.STARTED ? notice.at() : notice.start();
        Instant end = notice.phase() == MaintenanceNotice.Phase.ENDED ? notice.at() : notice.end();
        return new DiscordValues()
                .typed("target", target)
                .typed("reason", LegacyColors.strip(notice.reason()).strip())
                .typed("kind", notice.kind())
                .typed("staff", notice.actor())
                .plain("start", time(start, notice.at()))
                .plain("start_relative", relative(start))
                .plain("end", time(end, notice.at()))
                .plain("end_relative", relative(end))
                .plain("time", time(notice.at(), notice.at()));
    }

    private static String time(Instant time, Instant reference) {
        if (time == null) {
            return "";
        }
        boolean near = Duration.between(reference, time).abs().compareTo(CLOCK_ONLY) < 0;
        return "<t:" + time.getEpochSecond() + (near ? ":t>" : ":f>");
    }

    private static String relative(Instant time) {
        return time == null ? "" : "<t:" + time.getEpochSecond() + ":R>";
    }

    private static String chat(List<String> chat) {
        if (chat.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int index = chat.size() - 1; index >= 0; index--) {
            String line = DiscordText.withoutControls(chat.get(index)).replace("```", "'''") + "\n";
            if (text.length() + line.length() > MAX_CHAT) {
                break;
            }
            text.insert(0, line);
        }
        return "\n```\n" + text + "```";
    }
}
