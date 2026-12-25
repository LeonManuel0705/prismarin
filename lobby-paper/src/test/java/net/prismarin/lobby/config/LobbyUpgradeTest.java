// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LobbyUpgradeTest {

    private static final String ONE_DOT_ONE = """
            features:
              navigator: true
              double-jump: true
              leaderboards: true
            worlds:
            - world
            """;

    @TempDir
    Path directory;

    private final List<String> probed = new ArrayList<>();

    @Test
    void aLobbyFromOneDotOneKeepsItsNamesWhereAnotherPluginRegistersThem() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, ONE_DOT_ONE);

        LobbySettings settings = LobbySettings.load(file, "world", rival(Map.of("setspawn", "EssentialsSpawn")));

        assertTrue(settings.keepCommands());
        assertEquals(Map.of("setspawn", "EssentialsSpawn"), settings.upgrade().kept());
        assertTrue(Files.readString(file).contains("compatibility: keep"));
        List<String> notice = settings.upgrade().notice();
        assertTrue(notice.stream().anyMatch(line -> line.contains("/setspawn") && line.contains("EssentialsSpawn")));
        assertTrue(notice.getLast().contains("compatibility to auto"));
        assertFalse(String.join("\n", notice).contains("\u2014"));
        LobbySettings again = LobbySettings.load(file, "world", rival(Map.of("setspawn", "EssentialsSpawn")));
        assertFalse(again.upgrade().found());
        assertTrue(again.keepCommands());
    }

    @Test
    void onlyCommandsOfOneDotOneCountAndASwitchedOffLeaderboardDoesNot() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, ONE_DOT_ONE.replace("leaderboards: true", "leaderboards: false"));

        LobbySettings settings = LobbySettings.load(file, "world", rival(Map.of("leaderboard", "Holograms",
                "parkour", "Parkour", "jumppad", "JumpPads")));

        assertEquals(List.of("lobbybuild", "setspawn", "setvoid"), probed);
        assertTrue(settings.upgrade().found());
        assertFalse(settings.upgrade().warns());
        assertTrue(settings.upgrade().notice().isEmpty());
        assertFalse(settings.keepCommands());
        assertTrue(Files.readString(file).contains("compatibility: auto"));
    }

    @Test
    void newLobbiesAndLobbiesThatRanOneDotTwoStayAuto() throws IOException {
        Function<String, Optional<String>> everything = command -> Optional.of("EssentialsSpawn");
        Path fresh = directory.resolve("fresh.yml");
        Path ran = directory.resolve("ran.yml");
        Files.writeString(ran, ONE_DOT_ONE.replace("double-jump: true", "double-jump: true\n  parkour: true"));

        LobbySettings created = LobbySettings.load(fresh, "world", everything);
        LobbySettings later = LobbySettings.load(ran, "world", everything);

        assertFalse(created.upgrade().found());
        assertFalse(created.keepCommands());
        assertFalse(later.upgrade().found());
        assertFalse(later.keepCommands());
        assertTrue(Files.readString(ran).contains("compatibility: auto"));
    }

    @Test
    void theRivalIsTheFirstPluginByNameThatRegistersOneOfTheLabels() {
        Map<String, Set<String>> others = Map.of("zEssentials", Set.of("setspawn"),
                "EssentialsSpawn", Set.of("SetSpawn", "spawn"), "WorldEdit", Set.of("wand"));

        assertEquals(Optional.of("EssentialsSpawn"), LobbyUpgrade.rival(List.of("setspawn"), others));
        assertEquals(Optional.empty(), LobbyUpgrade.rival(List.of("lobbybuild", "build"), others));
    }

    @Test
    void declaredCommandsCountWithTheirAliasesInEitherForm() {
        Map<String, Map<String, Object>> declared = new HashMap<>();
        declared.put("SetSpawn", Map.of("aliases", List.of("ss", "spawnset")));
        declared.put("build", Map.of("aliases", "b"));
        declared.put("plain", null);

        assertEquals(Set.of("setspawn", "ss", "spawnset", "build", "b", "plain"), LobbyUpgrade.labels(declared));
    }

    private Function<String, Optional<String>> rival(Map<String, String> rivals) {
        return command -> {
            probed.add(command);
            return Optional.ofNullable(rivals.get(command));
        };
    }
}
