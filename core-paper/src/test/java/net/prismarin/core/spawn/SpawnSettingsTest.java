// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpawnSettingsTest {

    @TempDir
    Path directory;

    @Test
    void theDefaultsAreWrittenWithCommentsAndStayStable() throws IOException {
        Path file = directory.resolve("spawn.yml");

        SpawnSettings settings = SpawnSettings.load(file, "Gems");
        String text = Files.readString(file);

        assertTrue(text.startsWith("# Spawn:"), text);
        assertTrue(text.contains("warmup-seconds: 3"));
        assertTrue(text.contains("cooldown-seconds: 0"));
        assertTrue(text.contains("currency: gems"));
        assertTrue(text.contains("target: ''"), text);
        assertTrue(text.contains("default-world: ''"), text);
        assertTrue(text.contains("teleport-on-join: false"));
        assertTrue(text.contains("teleport-on-first-join: true"));
        assertTrue(text.contains("respawn-at-spawn: true"));
        assertTrue(text.contains("lobby-worlds:" + System.lineSeparator() + "- lobby" + System.lineSeparator()
                + "- world"), text);
        assertTrue(text.contains("group:<name>"));
        assertTrue(text.contains("MYSQL, MARIADB or MONGO"));
        assertTrue(text.contains("a bed, a respawn anchor or"), text);
        assertTrue(text.contains("prismarin.lobby.setspawn"));
        assertTrue(text.contains("prismarin.spawn.bypass-rules"));
        assertTrue(text.contains("mode: blacklist"), text);
        assertTrue(text.contains("- group:game"), text);
        assertTrue(text.contains("where a spawn was set"), text);
        for (String command : SpawnSettings.COMMANDS) {
            assertTrue(text.contains("  " + command + ": true"), command);
        }
        assertEquals(List.of(), settings.problems());
        assertEquals(TravelSettings.defaults("gems"), settings.teleport());
        assertEquals(Optional.empty(), settings.target());
        assertEquals("", settings.defaultWorld());
        assertEquals(PlaceRules.Mode.BLACKLIST, settings.use().mode());
        assertEquals(List.of(new PlaceRules.Entry(PlaceRules.Target.GROUP, "game", Optional.empty())),
                settings.use().entries());
        assertFalse(settings.use().allows("bedwars-1", "game", "world"));
        assertTrue(settings.use().allows("survival-1", "survival", "world"));
        assertFalse(settings.teleportOnJoin());
        assertTrue(settings.teleportOnFirstJoin());
        assertTrue(settings.respawnAtSpawn());
        assertEquals(List.of("lobby", "world"), settings.lobbyWorlds());
        assertTrue(SpawnSettings.COMMANDS.stream().allMatch(settings::command));
        assertEquals(SpawnSettings.defaults("gems"), settings);

        assertEquals(settings, SpawnSettings.load(file, "gems"));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void changedValuesAreKeptAndMissingOnesAdded() throws IOException {
        Path file = directory.resolve("spawn.yml");
        Files.writeString(file, """
                target: group:Lobby
                teleport-on-join: true
                respawn-at-spawn: false
                teleport:
                  warmup-seconds: 0
                  cooldown-seconds: 30
                lobby-worlds:
                - hub
                - Hub
                - lobby_2
                rules:
                  use:
                    mode: whitelist
                    list:
                    - group:survival
                commands:
                  setspawn: false
                """);

        SpawnSettings settings = SpawnSettings.load(file, "coins");

        assertEquals(List.of(), settings.problems());
        assertEquals(Optional.of(QueueTarget.group("lobby")), settings.target());
        assertTrue(settings.teleportOnJoin());
        assertTrue(settings.teleportOnFirstJoin());
        assertFalse(settings.respawnAtSpawn());
        assertEquals(new TravelSettings(0, 30, true, true, 0L, "coins"), settings.teleport());
        assertEquals(List.of("hub", "lobby_2"), settings.lobbyWorlds());
        assertEquals(PlaceRules.Mode.WHITELIST, settings.use().mode());
        assertTrue(settings.use().allows("survival-2", "survival", "world"));
        assertFalse(settings.use().allows("lobby-1", "lobby", "world"));
        assertTrue(settings.lobbyWorld("HUB"));
        assertFalse(settings.lobbyWorld("world"));
        assertFalse(settings.lobbyWorld(null));
        assertEquals(Set.of("setspawn"), settings.commandsOff());
        assertFalse(settings.command("setspawn"));
        assertTrue(settings.command("spawn"));
        String text = Files.readString(file);
        assertTrue(text.contains("target: group:Lobby"));
        assertTrue(text.contains("setspawn: false"));
        assertTrue(text.contains("teleport-on-first-join: true"));
        assertTrue(text.contains("cancel-on-damage: true"));
        assertEquals(settings, SpawnSettings.load(file, "coins"));
    }

    @Test
    void anEmptyLobbyWorldListStaysEmpty() throws IOException {
        Path file = directory.resolve("spawn.yml");
        Files.writeString(file, "lobby-worlds: []\nrules:\n  use:\n    list: []\n");

        SpawnSettings settings = SpawnSettings.load(file, "coins");

        assertEquals(List.of(), settings.lobbyWorlds());
        assertEquals(PlaceRules.EVERYWHERE, settings.use());
        assertFalse(settings.lobbyWorld("lobby"));
    }

    @Test
    void badValuesBecomeProblems() throws IOException {
        Path file = directory.resolve("spawn.yml");
        Files.writeString(file, """
                target: "group:"
                teleport-on-join: sometimes
                teleport-on-first-join: 3
                teleport:
                  warmup-seconds: -1
                lobby-worlds:
                - " "
                rules:
                  use:
                    mode: greylist
                commands:
                  home: false
                """);

        SpawnSettings settings = SpawnSettings.load(file, "coins");
        List<String> problems = settings.problems();

        assertEquals(Optional.empty(), settings.target());
        assertFalse(settings.teleportOnJoin());
        assertTrue(settings.teleportOnFirstJoin());
        assertEquals(0, settings.teleport().warmupSeconds());
        assertEquals(List.of(), settings.lobbyWorlds());
        assertTrue(contains(problems, "target 'group:'"), problems.toString());
        assertTrue(contains(problems, "teleport-on-join 'sometimes'"), problems.toString());
        assertTrue(contains(problems, "teleport-on-first-join '3'"), problems.toString());
        assertTrue(contains(problems, "teleport.warmup-seconds -1 is outside 0 to 300"), problems.toString());
        assertTrue(contains(problems, "lobby-worlds has an empty entry"), problems.toString());
        assertTrue(contains(problems, "commands.home is unknown"), problems.toString());
        assertTrue(contains(problems, "rules.use.mode 'greylist'"), problems.toString());
        assertEquals(PlaceRules.Mode.BLACKLIST, settings.use().mode());
        assertEquals(7, problems.size(), problems.toString());
    }

    @Test
    void theDefaultWorldIsOnlySetWhenItIsEmpty() throws IOException {
        Path file = directory.resolve("spawn.yml");

        assertTrue(SpawnSettings.setDefaultWorld(file, "coins", "my 'big' hub: 1"));

        String text = Files.readString(file);
        assertEquals("my 'big' hub: 1", SpawnSettings.load(file, "coins").defaultWorld());
        assertEquals(text, Files.readString(file));
        assertTrue(text.contains("# The world whose spawn counts everywhere"), text);
        assertFalse(SpawnSettings.setDefaultWorld(file, "coins", "other"));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void settingTheDefaultWorldKeepsTheOtherLines() throws IOException {
        Path file = directory.resolve("spawn.yml");
        SpawnSettings.load(file, "coins");
        List<String> before = Files.readAllLines(file);

        SpawnSettings.setDefaultWorld(file, "coins", "hub");

        List<String> after = Files.readAllLines(file);
        assertEquals(before.size(), after.size());
        for (int line = 0; line < before.size(); line++) {
            assertEquals(before.get(line).equals("default-world: ''") ? "default-world: hub" : before.get(line),
                    after.get(line));
        }
    }

    @Test
    void settingTheDefaultWorldKeepsTheNotesOfTheOwner() throws IOException {
        Path file = directory.resolve("spawn.yml");
        SpawnSettings.load(file, "coins");
        String text = Files.readString(file).replace("default-world: ''", "# ask first\ndefault-world: '' # the hub");
        Files.writeString(file, text);
        Path old = Files.createLink(directory.resolve("old.yml"), file);

        assertTrue(SpawnSettings.setDefaultWorld(file, "coins", "hub"));

        assertTrue(Files.readString(file).contains("# ask first"));
        assertTrue(Files.readString(file).contains("default-world: hub # the hub"));
        assertEquals(text, Files.readString(old), "the file is replaced and not written in place");
    }

    @Test
    void peekingNeverWrites() throws IOException {
        Path file = directory.resolve("spawn.yml");

        assertEquals(Optional.of(SpawnSettings.defaults("coins")), SpawnSettings.peek(file, "coins"));
        assertFalse(Files.exists(file));

        Files.writeString(file, "default-world: hub\n");
        assertEquals(Optional.of("hub"), SpawnSettings.peek(file, "coins").map(SpawnSettings::defaultWorld));
        assertEquals("default-world: hub\n", Files.readString(file));

        Files.writeString(file, "lobby-worlds: [\n");
        assertEquals(Optional.empty(), SpawnSettings.peek(file, "coins"));
    }

    @Test
    void targetsAreAServerOrAGroup() {
        List<String> problems = new ArrayList<>();

        assertEquals(Optional.empty(), SpawnSettings.target("", problems));
        assertEquals(Optional.empty(), SpawnSettings.target(null, problems));
        assertEquals(Optional.of(QueueTarget.server("lobby-1")), SpawnSettings.target(" Lobby-1 ", problems));
        assertEquals(Optional.of(QueueTarget.server("survival-1")), SpawnSettings.target("server:survival-1",
                problems));
        assertEquals(Optional.of(QueueTarget.group("survival")), SpawnSettings.target("group:survival", problems));
        assertEquals(List.of(), problems);

        for (String bad : List.of("group:", ":lobby", "world:lobby", "lobby 1", "group:two words", "a/b")) {
            List<String> found = new ArrayList<>();
            assertEquals(Optional.empty(), SpawnSettings.target(bad, found), bad);
            assertEquals(1, found.size(), bad);
        }
    }

    private static boolean contains(List<String> problems, String part) {
        return problems.stream().anyMatch(problem -> problem.contains(part));
    }
}
