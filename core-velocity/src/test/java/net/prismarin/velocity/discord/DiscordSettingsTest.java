// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscordSettingsTest {

    private static final String URL = "https://discord.com/api/webhooks/123456789012345678/" + FakeDiscord.TOKEN;

    @TempDir
    Path folder;

    private Path file(String... lines) throws IOException {
        Path file = folder.resolve(DiscordSettings.FILE_NAME);
        Files.writeString(file, String.join("\n", lines) + "\n");
        return file;
    }

    private DiscordSettings load(String... lines) throws IOException {
        return DiscordSettings.load(file(lines), DiscordWebhook::secure);
    }

    private static void assertProblems(DiscordSettings settings, String... expected) {
        assertEquals(List.of(expected), settings.problems());
    }

    @Test
    void aNewFileHasOneActiveEntryAndSendsNothingWithoutAWebhook() throws IOException {
        Path file = folder.resolve("new").resolve(DiscordSettings.FILE_NAME);
        DiscordSettings settings = DiscordSettings.load(file, DiscordWebhook::secure);

        assertProblems(settings);
        assertEquals(List.of(), settings.active());
        assertEquals(Map.of(), settings.webhooks());
        assertEquals(List.of("maintenance", "server-down", "server-up", "server-lag", "reports"),
                settings.entries().stream().map(DiscordEntry::id).toList());
        assertEquals(List.of("maintenance"), settings.entries().stream().filter(DiscordEntry::enabled)
                .map(DiscordEntry::id).toList());
        assertEquals(EnumSet.range(DiscordEvent.MAINTENANCE_SCHEDULED, DiscordEvent.MAINTENANCE_CANCELLED),
                EnumSet.copyOf(settings.entries().getFirst().events()));

        String text = Files.readString(file);
        assertTrue(text.contains("main: ''"), text);
        assertTrue(text.contains("# Several languages"), text);
        assertTrue(text.startsWith("# Discord messages of the network."), text);
        assertFalse(text.contains("\u2014") || text.contains("\u2013"), text);
        DiscordSettings.load(file, DiscordWebhook::secure);
        assertEquals(text, Files.readString(file));
    }

    @Test
    void theGermanExampleFromTheCommentsWorksAsWritten() throws IOException {
        List<String> comment = DiscordDefaults.COMMENTS.get("messages");
        int start = comment.indexOf("  maintenance-de:");
        DiscordSettings settings = load(("webhooks:\n  german: " + URL + "\nmessages:\n"
                + String.join("\n", comment.subList(start, comment.size()))).split("\n"));

        assertProblems(settings);
        assertEquals(List.of("maintenance-de"), settings.active().stream().map(DiscordEntry::id).toList());
        assertEquals("Die Wartung auf %target% ist vorbei.", settings.entries().getFirst().text()
                .of(DiscordEvent.MAINTENANCE_ENDED));
    }

    @Test
    void everyOptionIsRead() throws IOException {
        DiscordSettings settings = load("webhooks:", "  Main: " + URL, "messages:", "  Alerts:", "    webhook: MAIN",
                "    events: [server.down, SERVER.UP]", "    targets:", "      mode: whitelist",
                "      list: ['group:bedwars', network]", "    ping:", "      roles: [123456789012345678]",
                "      users: ['223456789012345678']", "    ping-everyone: true", "    username: Network",
                "    avatar: https://example.com/a.png", "    style: embed", "    text: '%server%'", "    embed:",
                "      title:", "        server.down: Down", "        server.up: Up", "      color: '#ff0000'",
                "      fields:", "      - name: Server", "        value: '%server%'", "        inline: true",
                "      footer: Foot", "      image: https://example.com/i.png");

        assertProblems(settings);
        DiscordEntry entry = settings.active().getFirst();
        assertEquals("alerts", entry.id());
        assertEquals(Set.of(DiscordEvent.SERVER_DOWN, DiscordEvent.SERVER_UP), entry.events());
        assertEquals(new DiscordTargets(true, List.of("group:bedwars", "network")), entry.targets());
        assertEquals(new DiscordEntry.Ping(List.of("123456789012345678"), List.of("223456789012345678"), true),
                entry.ping());
        assertEquals("Network", entry.username());
        DiscordEmbed embed = entry.embed().orElseThrow();
        assertEquals("Up", embed.title().of(DiscordEvent.SERVER_UP));
        assertEquals(0xFF0000, embed.color().of(DiscordEvent.SERVER_DOWN));
        assertEquals(List.of(new DiscordEmbed.Field("Server", "%server%", true)), embed.fields());
        assertEquals("https://example.com/i.png", embed.image());
        assertEquals("", embed.thumbnail());
        assertEquals(Optional.of(entry), settings.entry("ALERTS"));
    }

    @Test
    void mistakesAreNamedAndTheRestKeepsWorking() throws IOException {
        DiscordSettings settings = load("webhooks:", "  main: " + URL, "messages:", "  alerts:", "    webhook: main",
                "    events: [server.down, server.gone]", "    colour: red", "    style: box",
                "    text: '%server% %reason% %nothing%'", "    username: Discord News", "    avatar: a.png",
                "    ping:", "      roles: [admins]", "    targets:", "      mode: greylist", "  broken: text",
                "  silent:", "    webhook: main", "    events: [server.up, server.down]", "    text:",
                "      server.up: Up", "  empty:", "    webhook: main");

        assertProblems(settings,
                "messages.alerts: 'colour' is no option",
                "messages.alerts.events: 'server.gone' is no event, use " + String.join(", ", DiscordEvent.ids()),
                "messages.alerts.style 'box' is neither text nor embed, using text",
                "messages.alerts.text: %reason% has no value for the events of this entry",
                "messages.alerts.text: %nothing% has no value for the events of this entry",
                "messages.alerts.targets.mode 'greylist' is neither whitelist nor blacklist, using blacklist",
                "messages.alerts.ping.roles: 'admins' is no Discord ID, it is left out",
                "messages.alerts.username: Discord allows no name with discord or clyde in it, using the name of the"
                        + " webhook",
                "messages.alerts.avatar is no https:// address, it is left out",
                "messages.broken: expected keys such as webhook, events and text",
                "messages.silent.text has no text for server.down, nothing is sent then",
                "messages.empty.events is empty, the entry is left out");
        assertEquals(List.of("alerts", "silent"), settings.active().stream().map(DiscordEntry::id).toList());
    }

    @Test
    void noProblemAndNoTextOfTheSettingsHoldsAnAddress() throws IOException {
        DiscordSettings settings = load("webhooks:", "  main: " + URL.replace("https", "http"),
                "  good: " + URL, "  \"" + URL + "\": x", "messages:", "  alerts:", "    webhook: " + URL,
                "    events: [\"" + URL + "\", server.down]", "    \"" + FakeDiscord.TOKEN + "\": x",
                "    style: " + FakeDiscord.TOKEN, "    text: x", "    targets:", "      mode: " + URL,
                "      list: [\"" + URL + "\"]", "    ping:", "      users: [\"" + URL + "\"]", "  \"" + URL + "\":",
                "    webhook: good");

        assertEquals(10, settings.problems().size(), String.join("\n", settings.problems()));
        String all = settings + String.join("\n", settings.problems());
        assertFalse(all.contains("discord.com"), all);
        assertFalse(all.contains(FakeDiscord.TOKEN.substring(0, 12)), all);
        assertEquals(List.of(), settings.active());
    }

    @Test
    void limitsOfDiscordAreCheckedWhenLoading() throws IOException {
        StringBuilder fields = new StringBuilder();
        for (int number = 0; number < 26; number++) {
            fields.append("\n      - {name: a, value: b}");
        }
        DiscordSettings settings = load("webhooks: {main: ''}", "messages:", "  long:", "    webhook: main",
                "    events: server.down", "    style: embed", "    username: " + "u".repeat(81), "    text: "
                        + "x".repeat(1_901), "    embed:", "      title: " + "t".repeat(257), "      description: "
                        + "d".repeat(4_097), "      fields:" + fields);

        assertProblems(settings,
                "messages.long.text has more than 1900 characters, the rest is cut",
                "messages.long.embed.title has more than 256 characters, the rest is cut",
                "messages.long.embed.description has more than 4096 characters, the rest is cut",
                "messages.long.embed.fields: more than 25 fields, the rest is left out",
                "messages.long.username has more than 80 characters, the rest is cut");
        assertEquals(80, settings.entries().getFirst().username().length());
    }

    @Test
    void aBrokenFileNamesTheLineWithoutQuotingItAndStaysAsItIs() throws IOException {
        Path file = file("webhooks:", "  main: \"" + URL, "messages: {}");
        String before = Files.readString(file);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> DiscordSettings.load(file, DiscordWebhook::secure));

        assertTrue(error.getMessage().matches("discord\\.yml could not be read, see line \\d+"), error.getMessage());
        assertEquals(null, error.getCause());
        assertEquals(before, Files.readString(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://discord.com/api/webhooks/1/x", "- a\n- b"})
    void aFileWithoutSettingsIsNotOverwritten(String content) throws IOException {
        Path file = file(content);

        assertThrows(IllegalStateException.class, () -> DiscordSettings.load(file, DiscordWebhook::secure));
        assertEquals(content + "\n", Files.readString(file));
    }

    @Test
    void sectionsWithEverythingCommentedOutStayEmptyAndKeepTheComments() throws IOException {
        load();
        String fresh = Files.readString(folder.resolve(DiscordSettings.FILE_NAME)).replace("\r\n", "\n");
        String messages = fresh.lines().dropWhile(line -> !line.equals("messages:"))
                .map(line -> line.equals("messages:") ? line : "#" + line).collect(Collectors.joining("\n"));
        String[] files = {
                fresh.substring(0, fresh.indexOf("\nmessages:") + 1) + messages,
                fresh.replace("  main: ''", "#  main: 'https://example.com' my note"),
                fresh.lines().map(line -> "# mine " + line).collect(Collectors.joining("\n")),
                "webhooks:\n# my note\n"};

        for (String content : files) {
            Path file = file(content);
            DiscordSettings settings = DiscordSettings.load(file, DiscordWebhook::secure);

            assertEquals(List.of(), settings.active());
            String after = Files.readString(file);
            List<String> kept = content.lines().filter(line -> !line.isBlank()).toList();
            assertTrue(after.lines().toList().containsAll(kept), after);
            assertFalse(after.lines().toList().contains("messages:") && !kept.contains("messages:"), after);
            DiscordSettings.load(file, DiscordWebhook::secure);
            assertEquals(after, Files.readString(file));
        }
        assertEquals(List.of(), load(files[0]).entries());
        assertEquals(5, load(files[1]).problems().size());
    }

    @Test
    void anEmptyFileGetsTheDefaultsLikeAMissingOne() throws IOException {
        assertEquals(5, load("", "  ").entries().size());
        assertTrue(Files.readString(folder.resolve(DiscordSettings.FILE_NAME)).contains("main: ''"));
    }

    @Test
    void aFileThatCannotBeWrittenStillWorks() throws IOException {
        Path file = file("webhooks: {main: '" + URL + "'}", "messages:", "  entry:", "    webhook: main",
                "    events: server.down", "    text: x");
        String before = Files.readString(file);
        assertTrue(file.toFile().setWritable(false));
        try {
            DiscordSettings settings = DiscordSettings.load(file, DiscordWebhook::secure);

            assertEquals(1, settings.active().size());
            assertProblems(settings, "the comments could not be updated (AccessDeniedException), the settings work all"
                    + " the same");
            assertEquals(before, Files.readString(file));
        } finally {
            assertTrue(file.toFile().setWritable(true));
        }
        assertProblems(DiscordSettings.load(file, DiscordWebhook::secure));
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    @Test
    void entriesTheOwnerRemovedDoNotComeBack() throws IOException {
        DiscordSettings settings = load("webhooks: {main: ''}", "messages: {}");

        assertProblems(settings);
        assertEquals(List.of(), settings.entries());
    }
}
