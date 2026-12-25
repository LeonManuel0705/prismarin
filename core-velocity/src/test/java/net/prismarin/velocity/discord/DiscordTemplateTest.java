// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import net.prismarin.shared.admin.Report;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

class DiscordTemplateTest {

    private static final String ZERO = "\u200B";
    private static final Instant NOW = ManualClock.START;
    private static final String ROLE = "123456789012345678";
    private static final String USER = "223456789012345678";

    private static Report report(String target, String context, List<String> chat, int supporters) {
        Report report = new Report("a1b2", new UUID(0, 1), "Steve", new UUID(0, 2), target, "Hacking", "bw-1", 0L,
                true, "", 0L, chat, List.of(), "", context, "", target, 0L);
        for (int number = 0; number < supporters; number++) {
            report = report.support(new Report.Supporter(new UUID(1, number), "S" + number, "Hacking", 0L), List.of());
        }
        return report;
    }

    private static DiscordEntry legacy(String id) {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        try {
            DiscordDefaults.migrated(root, "https://discord.com/api/webhooks/1/x");
        } catch (SerializationException e) {
            throw new AssertionError(e);
        }
        DiscordSettings settings = DiscordSettings.read(root, DiscordWebhook::secure);
        assertEquals(List.of(), settings.problems());
        return settings.entry(id).orElseThrow();
    }

    private static DiscordEntry entry(String text, DiscordEntry.Ping ping) {
        return new DiscordEntry("entry", true, "main", Set.of(DiscordEvent.REPORT_CREATED),
                DiscordTargets.EVERYTHING, ping, PerEvent.always(text), Optional.empty(), "", "");
    }

    private static DiscordEntry entry(String text) {
        return entry(text, new DiscordEntry.Ping(List.of(), List.of(), false));
    }

    private static String content(DiscordEntry entry, DiscordEvent event, DiscordValues values) {
        return DiscordTemplate.message(entry, event, values).orElseThrow().get("content").getAsString();
    }

    private static DiscordValues reason(String reason) {
        return DiscordValues.report(report("Alex", "", List.of(), 0), "Steve", reason, false, NOW);
    }

    private static String version11Report(Report report, String reporter, String reason, boolean urgent) {
        String text = (urgent ? "URGENT " : "")
                + "Report " + report.id() + " (" + report.reporters() + "x): " + reporter + " -> "
                + report.targetName() + " (" + report.server() + "): " + reason + " | "
                + report.context() + version11Chat(report.chat());
        return text.length() > 1_900 ? text.substring(0, 1_900) : text;
    }

    private static String version11Chat(List<String> chat) {
        if (chat.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int i = chat.size() - 1; i >= 0; i--) {
            String line = chat.get(i).replace("```", "'''") + "\n";
            if (text.length() + line.length() > 1_400) {
                break;
            }
            text.insert(0, line);
        }
        return "\n```\n" + text + "```";
    }

    @Test
    void theMigratedEntriesSendExactlyThePayloadsOfVersion11() {
        ServerObservation observation = new ServerObservation("bw-1", false, true, true, true, 12.345D, NOW,
                null, Duration.ZERO);
        DiscordValues server = DiscordValues.server(observation);
        assertEquals(version11("Offline: bw-1"), DiscordTemplate.message(legacy("server-down"),
                DiscordEvent.SERVER_DOWN, server).orElseThrow());
        assertEquals(version11("Online: bw-1"), DiscordTemplate.message(legacy("server-up"), DiscordEvent.SERVER_UP,
                server).orElseThrow());
        assertEquals(version11("Low TPS on bw-1: 12.3"), DiscordTemplate.message(legacy("server-lag"),
                DiscordEvent.SERVER_LAG, server).orElseThrow());

        List<String> longChat = IntStream.range(0, 60)
                .mapToObj(number -> "> [12:00:" + number + "] Alex: *line* _number_ ```" + number + "```").toList();
        for (Report report : List.of(
                report("Alex", "1.21.11 · vanilla · 20 ms", List.of(), 0),
                report("Alex_", "1.21.11 · fabric · 20 ms · Nick Bob",
                        List.of("> [12:00] Alex: hi", "  Ben: 100%"), 1),
                report("Alex", "c".repeat(600), longChat, 3),
                report("Alex", "c".repeat(3_000), longChat, 3))) {
            for (boolean urgent : List.of(true, false)) {
                for (String reason : List.of("Hacking",
                        "50% off mail@example.com https://example.com/x [a] (b) ```x")) {
                    assertEquals(version11(version11Report(report, "Steve", reason, urgent)), DiscordTemplate.message(
                            legacy("reports"), DiscordEvent.REPORT_CREATED, DiscordValues.report(report, "Steve",
                                    reason, urgent, NOW)).orElseThrow());
                }
            }
        }
    }

    private static JsonObject version11(String content) {
        JsonObject body = new JsonObject();
        body.addProperty("content", content);
        JsonObject mentions = new JsonObject();
        mentions.add("parse", new JsonArray());
        body.add("allowed_mentions", mentions);
        return body;
    }

    @Test
    void typedMentionsAndMaskedLinksAreBrokenInEveryValue() {
        String typed = "@everyone @here <@" + USER + "> <@!" + USER + "> <@&" + ROLE + "> <#1>"
                + " [x](https://example.com)";
        String safe = "@" + ZERO + "everyone @" + ZERO + "here <" + ZERO + "@" + USER + "> <" + ZERO + "@!" + USER
                + "> <" + ZERO + "@&" + ROLE + "> <" + ZERO + "#1> [x]" + ZERO + "(https://example.com)";
        Report report = report(typed, typed, List.of(typed), 0);

        assertEquals("URGENT Report a1b2 (1x): " + safe + " -> " + safe + " (bw-1): " + safe + " | " + safe
                + "\n```\n" + safe + "\n```", content(legacy("reports"), DiscordEvent.REPORT_CREATED,
                DiscordValues.report(report, typed, typed, true, NOW)));

        DiscordEntry maintenance = entry("%reason%|%staff%|%kind%|%target%");
        assertEquals(String.join("|", safe, safe, safe, safe), content(maintenance, DiscordEvent.MAINTENANCE_STARTED,
                DiscordValues.maintenance(new MaintenanceNotice("1", MaintenanceNotice.Phase.STARTED,
                        MaintenanceNotice.Scope.SERVER, typed, typed, typed, NOW, null, NOW, typed), typed)));
    }

    @Test
    void aMentionPutTogetherFromTextAndValuesIsBrokenToo() {
        assertEquals("<" + ZERO + "@" + USER + ">", content(entry("<%reason%>"), DiscordEvent.REPORT_CREATED,
                reason("@" + USER)));
        assertEquals("<" + ZERO + "@" + USER + ">", content(entry("<@%reason%>"), DiscordEvent.REPORT_CREATED,
                reason(USER)));
        assertEquals("@" + ZERO + "everyone", content(entry("@%reason%"), DiscordEvent.REPORT_CREATED,
                reason("everyone")));
        assertEquals("<" + ZERO + "@" + ZERO + "everyone", content(entry("%reason%"), DiscordEvent.REPORT_CREATED,
                reason("<@everyone")));
        assertEquals("[Steve]" + ZERO + "(https://example.com)", content(entry("[%reporter%%reason%"),
                DiscordEvent.REPORT_CREATED, reason("](https://example.com)")));
        assertEquals("@" + ZERO + "everyone", content(entry("%reason%"), DiscordEvent.REPORT_CREATED,
                reason("@\u0000every\u0007one")));
    }

    @Test
    void mentionsAndLinksOfTheOwnerStay() {
        String text = "@here <@&" + ROLE + "> [Rules](https://example.com) ";
        assertEquals(text + "Spam", content(entry(text + "%reason%"), DiscordEvent.REPORT_CREATED, reason("Spam")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"%staff%", "%reporter%", "%%reason%%", "%chat%", "%reason%"})
    void placeholdersInTypedTextAreNeverFilled(String typed) {
        assertEquals("Reason: " + typed + " Steve", content(entry("Reason: %reason% %reporter%"),
                DiscordEvent.REPORT_CREATED, reason(typed)));
    }

    @Test
    void unknownPlaceholdersStayAndOnesWithoutValueAreEmpty() {
        assertEquals("100% %foo% Steve[]", content(entry("100% %foo% %reporter%[%end%]"),
                DiscordEvent.REPORT_CREATED, reason("x")));
    }

    @Test
    void onlyListedIdsArePingedAndTheyStandInFront() {
        DiscordEntry pinging = entry("Report: %reason%", new DiscordEntry.Ping(List.of(ROLE), List.of(USER), false));
        JsonObject body = DiscordTemplate.message(pinging, DiscordEvent.REPORT_CREATED, reason("<@" + USER
                + "> @everyone")).orElseThrow();

        assertEquals("<@&" + ROLE + "> <@" + USER + "> Report: <" + ZERO + "@" + USER + "> @" + ZERO + "everyone",
                body.get("content").getAsString());
        assertEquals("{\"parse\":[],\"roles\":[\"" + ROLE + "\"],\"users\":[\"" + USER + "\"]}",
                body.get("allowed_mentions").toString());
    }

    @Test
    void everyoneIsOnlyNotifiedWhenTheOwnerSwitchedItOn() {
        DiscordEntry.Ping everyone = new DiscordEntry.Ping(List.of(), List.of(), true);
        JsonObject body = DiscordTemplate.message(entry("Down", everyone), DiscordEvent.REPORT_CREATED, reason("x"))
                .orElseThrow();
        assertEquals("@everyone Down", body.get("content").getAsString());
        assertEquals("{\"parse\":[\"everyone\"]}", body.get("allowed_mentions").toString());
        assertEquals("@here Down", content(entry("@here Down", everyone), DiscordEvent.REPORT_CREATED, reason("x")));
        assertEquals("@everyone @" + ZERO + "here", content(entry("%reason%", everyone), DiscordEvent.REPORT_CREATED,
                reason("@here")));

        JsonObject without = DiscordTemplate.message(entry("@everyone Down"), DiscordEvent.REPORT_CREATED, reason("x"))
                .orElseThrow();
        assertEquals("{\"parse\":[]}", without.get("allowed_mentions").toString());
    }

    @Test
    void aTestShowsThePingsAndNotifiesNobody() {
        DiscordEntry pinging = entry("Down", new DiscordEntry.Ping(List.of(ROLE), List.of(USER), true));
        JsonObject body = DiscordTemplate.test(pinging, DiscordEvent.REPORT_CREATED, reason("x")).orElseThrow();

        assertEquals("[Test] @everyone <@&" + ROLE + "> <@" + USER + "> Down", body.get("content").getAsString());
        assertEquals("{\"parse\":[]}", body.get("allowed_mentions").toString());
        assertEquals(4_096, body.get("flags").getAsInt());
    }

    @Test
    void theContentStaysWithinTheLimitOfDiscordWithoutLosingAPing() {
        List<String> roles = LongStream.range(0, DiscordTemplate.MAX_PINGS)
                .mapToObj(number -> String.valueOf(12_345_678_901_234_567L + number) + "890").toList();
        DiscordEntry pinging = entry("x".repeat(1_880) + " <@&" + roles.getFirst() + ">",
                new DiscordEntry.Ping(roles, List.of(), true));
        String content = content(pinging, DiscordEvent.REPORT_CREATED, reason("x"));

        assertEquals(2_000, content.length());
        roles.forEach(role -> assertTrue(content.contains("<@&" + role + ">"), role));
        assertEquals("ab", DiscordText.cut("ab\uD83D\uDE00", 3));
    }

    private static DiscordEntry defaults() {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        DiscordDefaults.fill(root);
        return DiscordSettings.read(root, DiscordWebhook::secure).entry(DiscordDefaults.MAINTENANCE).orElseThrow();
    }

    private static MaintenanceNotice notice(MaintenanceNotice.Phase phase, String reason, Instant start, Instant end) {
        return new MaintenanceNotice("m1", phase, MaintenanceNotice.Scope.SERVER, "bw-1", "", reason, start, end, NOW,
                "Leon");
    }

    private static JsonObject embed(MaintenanceNotice notice) {
        return DiscordTemplate.message(defaults(), notice.phase().event(), DiscordValues.maintenance(notice, "bw-1"))
                .orElseThrow().getAsJsonArray("embeds").get(0).getAsJsonObject();
    }

    @Test
    void theDefaultMaintenanceMessageNamesTheTimesOfDiscord() {
        long now = NOW.getEpochSecond();
        JsonObject scheduled = embed(notice(MaintenanceNotice.Phase.SCHEDULED, "Update", NOW.plusSeconds(3_600),
                NOW.plus(Duration.ofDays(2))));

        assertEquals("Maintenance planned: bw-1", scheduled.get("title").getAsString());
        assertEquals("Update", scheduled.get("description").getAsString());
        assertEquals(0xFBBF24, scheduled.get("color").getAsInt());
        assertEquals("<t:" + (now + 3_600) + ":t> (<t:" + (now + 3_600) + ":R>)", value(scheduled, 0));
        assertEquals("<t:" + (now + 172_800) + ":f> (<t:" + (now + 172_800) + ":R>)", value(scheduled, 1));

        JsonObject ended = embed(notice(MaintenanceNotice.Phase.ENDED, "", NOW.minusSeconds(60),
                NOW.plusSeconds(600)));
        assertEquals("Maintenance over: bw-1", ended.get("title").getAsString());
        assertFalse(ended.has("description"));
        assertEquals("<t:" + now + ":t> (<t:" + now + ":R>)", value(ended, 1));
    }

    @Test
    void theReasonOfAMaintenanceHasNoColourCodes() {
        assertEquals("Big update for @" + ZERO + "everyone", embed(notice(MaintenanceNotice.Phase.STARTED,
                " §cBig §lupdate §rfor @§aeveryone ", NOW, null)).get("description").getAsString());

        MaintenanceNotice blank = notice(MaintenanceNotice.Phase.STARTED, " §c §r ", NOW, null);
        assertEquals("", DiscordValues.maintenance(blank, "bw-1").get("reason").text());
        assertFalse(embed(blank).has("description"));
    }

    private static String value(JsonObject embed, int field) {
        return embed.getAsJsonArray("fields").get(field).getAsJsonObject().get("value").getAsString();
    }

    @Test
    void aFieldWithoutAValueIsLeftOut() {
        JsonObject started = embed(notice(MaintenanceNotice.Phase.STARTED, "", null, null));

        assertEquals(1, started.getAsJsonArray("fields").size());
        assertEquals("Start", started.getAsJsonArray("fields").get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test
    void anEmbedStaysWithinTheLimitsOfDiscord() {
        List<DiscordEmbed.Field> fields = IntStream.range(0, 30)
                .mapToObj(number -> new DiscordEmbed.Field("n".repeat(200), "%reason%", false)).toList();
        DiscordEmbed embed = new DiscordEmbed(PerEvent.always("%reason%"), PerEvent.always("%reason%"),
                PerEvent.always(1), fields.subList(0, 3), PerEvent.always("f"), "", "");
        JsonObject small = json(embed);
        assertEquals(256, small.get("title").getAsString().length());
        assertEquals(1_024, value(small, 0).length());
        assertEquals(6_000, length(small));

        JsonObject many = json(new DiscordEmbed(PerEvent.always("t"), PerEvent.always(null), PerEvent.always(null),
                fields, PerEvent.always("f"), "", ""));
        assertTrue(length(many) <= 6_000);
        assertFalse(many.has("description"));
        assertFalse(many.has("color"));
    }

    private static JsonObject json(DiscordEmbed embed) {
        DiscordEntry entry = new DiscordEntry("entry", true, "main", Set.of(DiscordEvent.REPORT_CREATED),
                DiscordTargets.EVERYTHING, new DiscordEntry.Ping(List.of(), List.of(), false), PerEvent.always(null),
                Optional.of(embed), "Network", "https://example.com/a.png");
        JsonObject body = DiscordTemplate.message(entry, DiscordEvent.REPORT_CREATED, reason("r".repeat(9_000)))
                .orElseThrow();
        assertEquals("Network", body.get("username").getAsString());
        assertEquals("https://example.com/a.png", body.get("avatar_url").getAsString());
        return body.getAsJsonArray("embeds").get(0).getAsJsonObject();
    }

    private static int length(JsonObject embed) {
        int length = embed.get("title").getAsString().length()
                + embed.getAsJsonObject("footer").get("text").getAsString().length();
        length += embed.has("description") ? embed.get("description").getAsString().length() : 0;
        for (var field : embed.getAsJsonArray("fields")) {
            length += field.getAsJsonObject().get("name").getAsString().length()
                    + field.getAsJsonObject().get("value").getAsString().length();
        }
        return length;
    }

    @Test
    void nothingToSayMeansNoMessage() {
        assertTrue(DiscordTemplate.message(entry(null), DiscordEvent.REPORT_CREATED, reason("x")).isEmpty());
        assertTrue(DiscordTemplate.message(entry("%context%"), DiscordEvent.REPORT_CREATED, reason("x")).isEmpty());
    }

    @Test
    void everyEventHasASampleForTheTestCommand() {
        for (DiscordEvent event : DiscordEvent.values()) {
            DiscordValues values = DiscordSamples.values(event, "Leon", "PRISMARIN", NOW);
            String text = String.join(" ", event.placeholders().stream().map(name -> "%" + name + "%").toList());
            assertFalse(DiscordText.render(text, values).text().contains("%"), event.id());
            assertTrue(DiscordText.render(text, values).filled(), event.id());
        }
        assertEquals(9, Arrays.stream(DiscordEvent.values()).map(DiscordEvent::id).distinct().count());
    }
}
