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
        assertTrue(text.contains("teleport-on-join: false"));
        assertTrue(text.contains("teleport-on-first-join: true"));
        assertTrue(text.contains("respawn-at-spawn: true"));
        assertTrue(text.contains("lobby-worlds:" + System.lineSeparator() + "- lobby" + System.lineSeparator()
                + "- world"), text);
        assertTrue(text.contains("group:<name>"));
        assertTrue(text.contains("MYSQL or MONGO"));
        assertTrue(text.contains("bed or respawn anchor"));
        assertTrue(text.contains("prismarin.lobby.setspawn"));
        for (String command : SpawnSettings.COMMANDS) {
            assertTrue(text.contains("  " + command + ": true"), command);
        }
        assertEquals(List.of(), settings.problems());
        assertEquals(TravelSettings.defaults("gems"), settings.teleport());
        assertEquals(Optional.empty(), settings.target());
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
        Files.writeString(file, "lobby-worlds: []\n");

        SpawnSettings settings = SpawnSettings.load(file, "coins");

        assertEquals(List.of(), settings.lobbyWorlds());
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
        assertEquals(6, problems.size(), problems.toString());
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
