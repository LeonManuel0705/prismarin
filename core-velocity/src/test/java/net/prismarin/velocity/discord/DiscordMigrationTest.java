// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.prismarin.velocity.admin.AdminSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiscordMigrationTest {

    private static final String URL = "https://discord.com/api/webhooks/123456789012345678/" + FakeDiscord.TOKEN;
    private static final List<String> OLD = List.of("server-down", "server-up", "server-lag", "reports");
    private static final String NOTE = "# Moved to discord.yml, a URL written here is taken over on the next start.";

    private final Logs logs = new Logs();
    private Path admin;
    private Path discord;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        admin = folder.resolve("admin.yml");
        discord = folder.resolve(DiscordSettings.FILE_NAME);
    }

    private void admin(String url) throws IOException {
        Files.writeString(admin, String.join("\n", "# PRISMARIN admin settings for the proxy.",
                "# Changes take effect after a proxy restart.", "",
                "# Outage and performance alerts for staff with prismarin.staff.alerts.", "alerts:",
                "  # Optional Discord webhook URL that also receives alerts and reports.",
                "  discord-webhook: " + url, "  interval-seconds: 20", "  low-tps: 17.5", ""));
    }

    private void start() {
        new DiscordMigration(admin, discord, DiscordWebhook::secure, logs.logger()).run();
        AdminSettings.load(admin);
    }

    private DiscordSettings settings() {
        return DiscordSettings.load(discord, DiscordWebhook::secure);
    }

    private List<String> active() {
        return settings().active().stream().map(DiscordEntry::id).toList();
    }

    @Test
    void theWebhookOfVersion11MovesWithTheFourMessagesAndTheOldKeyIsEmptied() throws IOException {
        admin(URL);

        start();

        assertEquals(OLD, active());
        assertEquals(List.of(), settings().problems());
        assertEquals(URL, settings().webhooks().get("main").uri().toString());
        String text = Files.readString(admin).replace("\r\n", "\n");
        assertFalse(text.contains("://"), text);
        assertTrue(text.contains("  discord-webhook: ''\n"), text);
        assertTrue(text.contains("  " + NOTE), text);
        AdminSettings settings = AdminSettings.load(admin);
        assertEquals(20, settings.alertIntervalSeconds());
        assertEquals(17.5D, settings.lowTps());
        assertEquals(1, logs.lines().size());
        assertFalse(logs.leaked());
    }

    @Test
    void aSecondStartChangesNothing() throws IOException {
        admin(URL);
        start();
        settings();
        String first = Files.readString(discord);
        String firstAdmin = Files.readString(admin);

        start();
        settings();

        assertEquals(first, Files.readString(discord));
        assertEquals(firstAdmin, Files.readString(admin));
        assertEquals(1, logs.lines().size());
    }

    @Test
    void anInterruptedMoveOnlyEmptiesTheOldKey() throws IOException {
        admin(URL);
        start();
        settings();
        String moved = Files.readString(discord);
        admin(URL);

        start();
        settings();

        assertEquals(moved, Files.readString(discord));
        assertFalse(Files.readString(admin).contains("://"));
        assertEquals(OLD, active());
    }

    @Test
    void anUnreadableDiscordFileLeavesBothFilesAlone() throws IOException {
        admin(URL);
        Files.writeString(discord, "webhooks:\n  main: \"" + URL + "\n");
        String broken = Files.readString(discord);

        start();

        assertEquals(broken, Files.readString(discord));
        assertTrue(Files.readString(admin).contains(URL));
        assertEquals(1, logs.warnings().size());
        assertTrue(logs.warnings().getFirst().contains("discord.yml could not be read, see line"),
                logs.warnings().getFirst());
        assertFalse(logs.leaked());
    }

    @Test
    void anotherWebhookJoinsAnExistingFileWithoutTouchingItsEntries() throws IOException {
        settings();
        admin(URL);

        start();

        assertEquals(List.of("server-down-2", "server-up-2", "server-lag-2", "reports-2"), active());
        DiscordSettings settings = settings();
        assertEquals(List.of("alerts"), List.copyOf(settings.webhooks().keySet()));
        assertTrue(settings.entry("maintenance").orElseThrow().enabled());
        assertFalse(settings.entry("server-down").orElseThrow().enabled());
        assertFalse(Files.readString(admin).contains("://"));
    }

    @Test
    void theNotesOfTheOwnerStayInBothFiles() throws IOException {
        settings();
        Files.writeString(discord, "# Ask before you change this\n\n" + Files.readString(discord));
        admin(URL + " # the staff channel");

        start();
        settings();

        String moved = Files.readString(discord);
        assertTrue(moved.contains(URL));
        assertTrue(moved.startsWith("# Ask before you change this"), moved);
        String text = Files.readString(admin);
        assertTrue(text.contains("  discord-webhook: '' # the staff channel"), text);
    }

    @Test
    void anAddressThatNeverWorkedStaysWhereItIs() throws IOException {
        admin("http://discord.com/api/webhooks/1/" + FakeDiscord.TOKEN);

        start();

        assertTrue(Files.notExists(discord));
        assertTrue(Files.readString(admin).contains(FakeDiscord.TOKEN));
        assertEquals(1, logs.warnings().size());
        assertFalse(logs.leaked());
    }

    @Test
    void aFileThatHoldsTheAddressWithoutTheOldMessagesIsNamed() throws IOException {
        Files.writeString(discord, String.join("\n", "webhooks:", "  staff: " + URL, "messages:", "  outages:",
                "    webhook: staff", "    events: [server.down, server.up]", "    text: '%server%'", "  reports:",
                "    enabled: false", "    webhook: staff", "    events: report.created", "    text: '%reason%'", ""));
        admin(URL);

        start();

        assertEquals(List.of("discord.yml already holds the webhook of admin.yml, but no active entry there has"
                + " server.lag, report.created. Version 1.1 sent these alerts and reports, now they stay away until an"
                + " entry has them"), logs.warnings());
        assertEquals(List.of("outages"), active());
        assertFalse(Files.readString(admin).contains("://"));
        assertFalse(logs.leaked());
    }

    @Test
    void anAdminFileThatCannotBeWrittenIsNamedAsTheOnlyProblem() throws IOException {
        AdminSettings.load(admin);
        Files.writeString(admin, Files.readString(admin).replace("alerts:", "alerts:\n  discord-webhook: " + URL));
        String before = Files.readString(admin);
        assertTrue(admin.toFile().setWritable(false));
        try {
            start();
            start();
        } finally {
            assertTrue(admin.toFile().setWritable(true));
        }

        assertEquals(OLD, active());
        assertEquals(before, Files.readString(admin));
        String warning = "discord.yml holds the Discord webhook now and is in use, only the old key could not be"
                + " emptied. Empty alerts.discord-webhook in admin.yml yourself: admin.yml could not be written"
                + " (AccessDeniedException)";
        assertEquals(List.of(warning, warning), logs.warnings());
        start();
        assertFalse(Files.readString(admin).contains("://"));
        assertFalse(logs.leaked());
    }

    @Test
    void aBrokenAdminFileIsNamedWithoutQuotingTheAddress() throws IOException {
        admin("\"" + URL);
        String broken = Files.readString(admin);

        IllegalStateException error = assertThrows(IllegalStateException.class, this::start);

        assertTrue(error.getMessage().matches("admin\\.yml could not be read, see line \\d+"), error.getMessage());
        assertNull(error.getCause());
        assertEquals(broken, Files.readString(admin));
        assertTrue(Files.notExists(discord));
        assertEquals(List.of(), logs.lines());
    }

    @Test
    void withoutAnOldWebhookNothingHappens() throws IOException {
        start();
        assertFalse(Files.readString(admin).contains("discord"));
        admin("''");
        start();

        assertTrue(Files.notExists(discord));
        assertTrue(Files.readString(admin).contains(NOTE));
        assertEquals(List.of(), logs.lines());
    }
}
