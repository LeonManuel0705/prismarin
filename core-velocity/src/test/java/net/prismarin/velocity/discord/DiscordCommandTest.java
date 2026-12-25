// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.velocity.discord.FakeDiscord.Reply;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiscordCommandTest {

    private final ManualClock clock = new ManualClock();
    private final Logs logs = new Logs();
    private final List<String> chat = new CopyOnWriteArrayList<>();
    private final Player staff = mock(Player.class);
    private FakeDiscord discord;
    private DiscordService service;
    private DiscordCommand command;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() throws IOException {
        discord = new FakeDiscord();
        when(staff.getUsername()).thenReturn("Leon");
        when(staff.getEffectiveLocale()).thenReturn(Locale.ENGLISH);
        doAnswer(call -> chat.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(staff).sendMessage(any(Component.class));
        ProxyMessages messages = new ProxyMessages(new YamlLocaleService(folder, "en", BrandingTags.formatter(
                ConfigLoader.load(folder.resolve("config.yml"), List.of()).branding())), Locale.ENGLISH,
                new PlayerLocaleRegistry());
        service = new DiscordService(folder.resolve(DiscordSettings.FILE_NAME), FakeDiscord::accepts,
                new DiscordSender(clock, clock::pause, DiscordSender.Timeouts.DEFAULT, logs.logger()), null,
                server -> Optional.empty(), () -> "PRISMARIN", clock, logs.logger());
        command = new DiscordCommand(service, messages);
    }

    @AfterEach
    void tearDown() {
        service.close();
        discord.close();
    }

    private void settings(String... lines) throws IOException {
        Files.writeString(folder.resolve(DiscordSettings.FILE_NAME), String.join("\n", lines) + "\n");
        service.start();
    }

    private void twoEntries() throws IOException {
        settings("webhooks:", "  main: " + discord.url("main"), "  empty: ''", "messages:", "  outages:",
                "    webhook: main", "    events: [server.down]", "    text: '%server%'", "  other:",
                "    webhook: empty", "    events: [server.up]", "    text: '%server%'");
    }

    private List<String> run(int answers, String... args) {
        chat.clear();
        command.run(staff, args);
        FakeDiscord.await(() -> chat.size() >= answers);
        return chat.stream().map(line -> line.replace("PRISMARIN | ", "")).toList();
    }

    @Test
    void wrongArgumentsShowTheUsage() throws IOException {
        twoEntries();
        List<String> usage = List.of("Usage: /prismarinproxy discord test [entry]");

        assertEquals(usage, run(1, "discord"));
        assertEquals(usage, run(1, "discord", "send"));
        assertEquals(usage, run(1, "discord", "test", "outages", "now"));
        assertEquals(List.of(), discord.requests());
    }

    @Test
    void theResultOfEachEntryIsReported() throws IOException {
        twoEntries();

        assertEquals(List.of("Sending a test to Discord: outages. It notifies nobody.",
                "outages arrived in Discord."), run(2, "discord", "test"));
        assertEquals(List.of("Sending a test to Discord: outages. It notifies nobody.",
                "outages arrived in Discord."), run(2, "discord", "TEST", "Outages"));
        assertEquals("other has no webhook yet. Its address goes into discord.yml under webhooks.",
                run(2, "discord", "test", "other").getLast());
        discord.next(Reply.of(400, "{\"message\": \"Bad " + discord.url("main") + "\"}"));
        assertEquals("outages: Discord refused the message. (HTTP 400, Bad [webhook])",
                run(2, "discord", "test", "outages").getLast());
        discord.next(Reply.of(404));
        assertEquals("outages: Discord does not know this webhook any more. Put a new address into discord.yml and"
                + " run /prismarinproxy reload.", run(2, "discord", "test", "outages").getLast());
        assertFalse(logs.leaked());
    }

    @Test
    void unknownEntriesAndAddressesTypedByMistakeAreNamedWithoutTheAddress() throws IOException {
        twoEntries();

        assertEquals(List.of("discord.yml has no entry nothing."), run(1, "discord", "test", "nothing"));
        assertEquals(List.of("discord.yml has no entry (hidden)."), run(1, "discord", "test", discord.url("main")));
    }

    @Test
    void withoutAWebhookThereIsNothingToTest() throws IOException {
        service.start();

        assertEquals(List.of("discord.yml has no active entry with a webhook yet."), run(1, "discord", "test"));
    }

    @Test
    void suggestionsNameTheEntries() throws IOException {
        twoEntries();

        assertEquals(List.of("test"), command.suggest(new String[] {"discord", "T"}));
        assertEquals(List.of("outages", "other"), command.suggest(new String[] {"discord", "test", "o"}));
        assertEquals(List.of("other"), command.suggest(new String[] {"discord", "test", "ot"}));
        assertEquals(List.of(), command.suggest(new String[] {"discord", "send", ""}));
        assertEquals(List.of(), command.suggest(new String[] {"discord", "test", "other", ""}));
    }
}
