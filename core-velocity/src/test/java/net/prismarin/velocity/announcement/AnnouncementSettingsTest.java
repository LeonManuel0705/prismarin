// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementDisplay;
import net.prismarin.api.brand.Branding;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.text.TextFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnnouncementSettingsTest {

    @TempDir
    Path directory;

    private AnnouncementSettings load(String yaml) throws IOException {
        Path file = directory.resolve(AnnouncementSettings.FILE_NAME);
        Files.writeString(file, yaml, StandardCharsets.UTF_8);
        return AnnouncementSettings.load(file, "en");
    }

    private static List<String> ids(AnnouncementSettings settings) {
        return settings.announcements().stream().map(Announcement::id).toList();
    }

    @Test
    void theFirstStartWritesCommentedDefaultsWithEveryExampleSwitchedOff() throws IOException {
        Path file = directory.resolve(AnnouncementSettings.FILE_NAME);

        AnnouncementSettings settings = AnnouncementSettings.load(file, "de");

        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.startsWith("# Automatic announcements on the proxy."), written);
        assertTrue(written.contains("# The bundled announcements below have enabled: false"), written);
        assertTrue(written.contains("# Seconds between two announcements, 10 to 86400."), written);
        assertTrue(written.contains("# One entry per announcement"), written);
        assertFalse(written.contains("—") || written.contains("–"));
        assertTrue(written.contains("<click:run_command:\"/vote\">"), written);
        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(300, settings.intervalSeconds());
        assertEquals(AnnouncementSettings.Order.SEQUENTIAL, settings.order());
        assertEquals(0, settings.minPlayers());
        assertTrue(settings.toggle().enabled());
        assertEquals("", settings.toggle().permission());
        assertEquals(List.of("announcements"), settings.commands());
        assertEquals(List.of("vote", "discord", "lobby-players"), ids(settings));
        assertTrue(settings.announcements().stream().noneMatch(Announcement::enabled));
        settings.announcements().forEach(announcement -> assertEquals(Set.of("de", "en"), announcement.languages()));
        Announcement lobby = settings.find("lobby-players").orElseThrow();
        assertEquals(AnnouncementDisplay.BOSS_BAR, lobby.display());
        assertEquals(List.of("lobby"), lobby.groups());
        assertEquals(Announcement.BossBarOptions.DEFAULT, lobby.bossBar());
        assertTrue(settings.find("vote").orElseThrow().text(Locale.GERMAN, Locale.ENGLISH)
                .contains("<click:run_command:\"/vote\">"));
        assertTrue(settings.find("discord").orElseThrow().text(Locale.ENGLISH, Locale.ENGLISH)
                .contains("<click:open_url:\"https://example.com/discord\">"));

        assertEquals(settings, AnnouncementSettings.load(file, "de"));
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(settings, AnnouncementSettings.defaults("de"));
    }

    @Test
    void theBundledExamplesRenderWithWorkingLinksInBothLanguages() {
        TextFormatter formatter = BrandingTags.formatter(Branding.DEFAULT);
        AnnouncementSettings settings = AnnouncementSettings.defaults("en");
        Map<String, ClickEvent> clicks = Map.of("vote", ClickEvent.runCommand("/vote"),
                "discord", ClickEvent.openUrl("https://example.com/discord"));

        for (Announcement announcement : settings.announcements()) {
            for (Locale language : List.of(Locale.GERMAN, Locale.ENGLISH)) {
                Component rendered = formatter.format(announcement.text(language, Locale.ENGLISH),
                        Placeholder.unparsed("player", "Lea"), Placeholder.unparsed("online", "1,234"));
                String plain = PlainTextComponentSerializer.plainText().serialize(rendered);
                assertFalse(plain.contains("<") || plain.contains("%") || plain.contains("\""),
                        announcement.id() + " " + plain);
                ClickEvent expected = clicks.get(announcement.id());
                if (expected != null) {
                    assertEquals(List.of(expected), events(rendered, Component::clickEvent), announcement.id());
                    assertEquals(1, events(rendered, Component::hoverEvent).size(), announcement.id());
                }
            }
        }
    }

    private static <T> List<T> events(Component component, Function<Component, T> event) {
        List<T> found = new ArrayList<>();
        T own = event.apply(component);
        if (own != null && !found.contains(own)) {
            found.add(own);
        }
        for (Component child : component.children()) {
            for (T value : events(child, event)) {
                if (!found.contains(value)) {
                    found.add(value);
                }
            }
        }
        return found;
    }

    @Test
    void everyOptionOfAnEntryIsRead() throws IOException {
        AnnouncementSettings settings = load("""
                interval-seconds: 120
                order: random
                min-players: 5
                toggle:
                  enabled: true
                  permission: prismarin.premium
                commands:
                  - "/News"
                  - ann
                announcements:
                  sale:
                    display: title
                    servers: [Lobby-1]
                    groups:
                      - bedwars
                    permission: "!prismarin.premium"
                    text:
                      de: "<gold>Rabatt</gold><newline>Heute 20 Prozent auf alles"
                      EN_us: "<gold>Sale</gold><newline>Today 20 percent off"
                    title:
                      fade-in-millis: 100
                      stay-millis: 2000
                      fade-out-millis: 400
                  bar:
                    enabled: false
                    display: boss_bar
                    text: "One text for every language"
                    boss-bar:
                      color: purple
                      style: notched_10
                      seconds: 30
                  lines:
                    text:
                      en:
                        - "first line"
                        - "second line"
                  block:
                    display: action-bar
                    text:
                      de: |
                        Mit Zeilenumbruch am Ende
                """);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(120, settings.intervalSeconds());
        assertEquals(AnnouncementSettings.Order.RANDOM, settings.order());
        assertEquals(5, settings.minPlayers());
        assertEquals("prismarin.premium", settings.toggle().permission());
        assertEquals(List.of("news", "ann"), settings.commands());
        assertEquals(List.of("sale", "bar", "lines", "block"), ids(settings));

        Announcement sale = settings.find("SALE").orElseThrow();
        assertTrue(sale.enabled());
        assertEquals(AnnouncementDisplay.TITLE, sale.display());
        assertEquals(List.of("lobby-1"), sale.servers());
        assertEquals(List.of("bedwars"), sale.groups());
        assertEquals("!prismarin.premium", sale.permission());
        assertEquals(List.of("de", "en-us"), List.copyOf(sale.languages()));
        assertEquals(new Announcement.TitleOptions(100, 2_000, 400), sale.title());

        Announcement bar = settings.find("bar").orElseThrow();
        assertFalse(bar.enabled());
        assertEquals(AnnouncementDisplay.BOSS_BAR, bar.display());
        assertEquals(new Announcement.BossBarOptions(BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10, 30),
                bar.bossBar());
        assertEquals(Map.of("en", "One text for every language"), bar.texts());

        Announcement lines = settings.find("lines").orElseThrow();
        assertEquals(AnnouncementDisplay.CHAT, lines.display());
        assertEquals("first line\nsecond line", lines.text(Locale.ENGLISH, Locale.ENGLISH));
        assertEquals("Mit Zeilenumbruch am Ende", settings.find("block").orElseThrow()
                .text(Locale.GERMAN, Locale.ENGLISH));
    }

    @Test
    void aSingleTextBelongsToTheNetworkLanguage() throws IOException {
        Path file = directory.resolve(AnnouncementSettings.FILE_NAME);
        Files.writeString(file, "announcements:\n  tip:\n    text: \"Hallo\"\n", StandardCharsets.UTF_8);

        assertEquals(Map.of("de-de", "Hallo"), AnnouncementSettings.load(file, "de_DE").find("tip").orElseThrow()
                .texts());
        assertEquals(Map.of("en", "Hallo"), AnnouncementSettings.load(file, "?").find("tip").orElseThrow().texts());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaultsAndIsLeftAlone() throws IOException {
        Path file = directory.resolve(AnnouncementSettings.FILE_NAME);
        String broken = "interval-seconds: [unclosed\nannouncements:\n  vote: {\n";
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        AnnouncementSettings settings = AnnouncementSettings.load(file, "en");

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith("announcements.yml could not be read, using the defaults"));
        assertEquals(300, settings.intervalSeconds());
        assertEquals(List.of("vote", "discord", "lobby-players"), ids(settings));
        assertTrue(settings.announcements().stream().noneMatch(Announcement::enabled));
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void wrongValuesAreRepairedOrSkippedWithAProblemEach() throws IOException {
        AnnouncementSettings settings = load("""
                interval-seconds: 2
                order: shuffle
                min-players: -1
                commands:
                  - "two words"
                announcements:
                  "Bad Id!":
                    text: "x"
                  no-text:
                    display: chat
                  empty-text:
                    text:
                      de: ""
                  wrong-language:
                    text:
                      german: "Hallo"
                      en: "Hello"
                  typo:
                    display: hologram
                    colour: red
                    text: "Still shown in chat"
                    boss-bar:
                      color: rainbow
                      style: wavy
                      seconds: 999
                    title:
                      stay-millis: -4
                      size: big
                  half-permission:
                    permission: "!"
                    text: "x"
                  spaced-permission:
                    permission: "prismarin. vip"
                    text: "x"
                  scalar: "just text"
                """);

        assertEquals(10, settings.intervalSeconds());
        assertEquals(AnnouncementSettings.Order.SEQUENTIAL, settings.order());
        assertEquals(0, settings.minPlayers());
        assertEquals(List.of("announcements"), settings.commands());
        assertEquals(List.of("wrong-language", "typo"), ids(settings));
        assertEquals(Set.of("en"), settings.find("wrong-language").orElseThrow().languages());
        Announcement typo = settings.find("typo").orElseThrow();
        assertEquals(AnnouncementDisplay.CHAT, typo.display());
        assertEquals(new Announcement.BossBarOptions(BossBar.Color.BLUE, BossBar.Overlay.PROGRESS, 300),
                typo.bossBar());
        assertEquals(0, typo.title().stayMillis());
        List<String> problems = settings.problems();
        for (String expected : List.of("interval-seconds", "order", "min-players", "commands",
                "announcements.Bad Id!", "announcements.no-text.text", "announcements.empty-text.text.de",
                "announcements.wrong-language.text.german", "announcements.typo.display",
                "announcements.typo.colour", "announcements.typo.boss-bar.color", "announcements.typo.boss-bar.style",
                "announcements.typo.boss-bar.seconds", "announcements.typo.title.stay-millis",
                "announcements.typo.title.size", "announcements.half-permission.permission",
                "announcements.spaced-permission.permission", "announcements.scalar")) {
            assertTrue(problems.stream().anyMatch(problem -> problem.startsWith(expected)), expected + " " + problems);
        }
        problems.forEach(problem -> assertFalse(problem.contains("—"), problem));
    }

    @Test
    void doubledIdsListsAndUnclearSwitchesAreCaughtSafely() throws IOException {
        AnnouncementSettings settings = load("""
                announcements:
                  Vote:
                    text: "first"
                  vote:
                    text: "second"
                  typo:
                    enabled: "aus"
                    text: "Not sent by accident"
                  quoted:
                    enabled: "false"
                    text: "Off"
                  plain:
                    enabled: yes
                    text: "On"
                """);

        assertEquals(List.of("vote", "typo", "quoted", "plain"), ids(settings));
        assertEquals("first", settings.find("vote").orElseThrow().text(Locale.ENGLISH, Locale.ENGLISH));
        assertFalse(settings.find("typo").orElseThrow().enabled());
        assertFalse(settings.find("quoted").orElseThrow().enabled());
        assertTrue(settings.find("plain").orElseThrow().enabled());
        assertEquals(2, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().stream().anyMatch(problem -> problem.startsWith("announcements.vote: the id")));
        assertTrue(settings.problems().stream().anyMatch(problem -> problem.startsWith("announcements.typo.enabled")));

        AnnouncementSettings list = load("""
                announcements:
                  - id: vote
                    text: "Vote"
                """);
        assertTrue(list.announcements().isEmpty());
        assertTrue(list.problems().stream().anyMatch(problem -> problem.startsWith("announcements: expected")),
                list.problems().toString());
    }

    @Test
    void aBareAnnouncementsKeyCountsAsMissingAndGetsTheSwitchedOffExamples() throws IOException {
        AnnouncementSettings settings = load("announcements:\n");

        assertEquals(List.of("vote", "discord", "lobby-players"), ids(settings));
        assertTrue(settings.announcements().stream().noneMatch(Announcement::enabled));
        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
    }

    @Test
    void anEmptyListOfAnnouncementsStaysEmpty() throws IOException {
        AnnouncementSettings settings = load("announcements: {}\n");

        assertTrue(settings.announcements().isEmpty());
        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        String written = Files.readString(directory.resolve(AnnouncementSettings.FILE_NAME), StandardCharsets.UTF_8);
        assertFalse(written.contains("vote:"), written);
        assertTrue(written.contains("interval-seconds: 300"), written);
    }

    @Test
    void theToggleCanNeedAPermissionOrBeSwitchedOff() {
        AnnouncementSettings.Toggle everybody = new AnnouncementSettings.Toggle(true, "");
        AnnouncementSettings.Toggle premium = new AnnouncementSettings.Toggle(true, " prismarin.premium ");

        assertTrue(everybody.allows(permission -> false));
        assertEquals("prismarin.premium", premium.permission());
        assertTrue(premium.allows(Set.of("prismarin.premium")::contains));
        assertFalse(premium.allows(permission -> false));
        assertFalse(new AnnouncementSettings.Toggle(false, "").allows(permission -> true));
        assertEquals("", new AnnouncementSettings.Toggle(true, null).permission());
        assertEquals(Optional.of(AnnouncementSettings.Order.RANDOM), AnnouncementSettings.Order.byId(" Random "));
        assertEquals(Optional.empty(), AnnouncementSettings.Order.byId("shuffle"));
    }
}
