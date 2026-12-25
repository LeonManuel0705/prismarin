// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.prismarin.core.CoreModules;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.cosmetics.CosmeticSettings;
import net.prismarin.core.essentials.EssentialsSettings;
import net.prismarin.core.joinme.BackendJoinMeSettings;
import net.prismarin.core.nick.NickSettings;
import net.prismarin.core.reward.DailyRewardSettings;
import net.prismarin.core.staff.StaffModeSettings;
import net.prismarin.core.stats.StatsSettings;
import net.prismarin.shared.chatfilter.ChatFilterSettings;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.PlatformSettings;
import net.prismarin.shared.config.ReleasedFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ReleasedFilesTest {

    private static final List<Consumer<Path>> CONFIG = List.of(
            file -> ConfigLoader.load(file, CoreModules.ALL),
            file -> CompatibilitySettings.load(file, plugin -> false),
            MenuSettings::load,
            GameStateSettings::load,
            VanishSettings::load,
            RankDisplaySettings::load,
            PlatformSettings::load,
            StaffModeSettings::load,
            EssentialsSettings::load);
    private static final Map<String, Consumer<Path>> LOADERS = Map.of(
            "config.yml", ReleasedFilesTest::loadConfig,
            "chat-filter.yml", file -> ChatFilterSettings.load(file, false),
            "cosmetics.yml", file -> CosmeticSettings.load(file, List.of("coins", "gems"), true),
            "daily-rewards.yml", DailyRewardSettings::load,
            "joinme.yml", BackendJoinMeSettings::load,
            "nick.yml", NickSettings::load,
            "stats.yml", StatsSettings::load);

    private static final Map<String, String> REMOVED_KEYS = Map.of("config.yml", "auto-detect");

    @TempDir
    Path folder;

    static Set<String> files() {
        return LOADERS.keySet();
    }

    @Test
    void yamlFilesAreWrittenOnlyThroughYamlFiles() throws IOException {
        ReleasedFile.assertOnlyYamlFilesWrites();
    }

    @ParameterizedTest
    @MethodSource("files")
    void noOldCommentStaysInAFileOf112(String name) throws IOException {
        new ReleasedFile(folder, name, LOADERS.get(name)).assertNoOldCommentStays();
    }

    @ParameterizedTest
    @MethodSource("files")
    void theNotesOfTheOwnerStayInAFileOf112(String name) throws IOException {
        new ReleasedFile(folder, name, LOADERS.get(name))
                .assertNotesStay(REMOVED_KEYS.getOrDefault(name, "none"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', textBlock = """
            config.yml; mapping; without case.
            nick.yml; weight; Tab list sort weight. -1: the weight of the group, else 0.
            """)
    void commentsOfOlderReleasesLeave(String name, String key, String comment) throws IOException {
        ReleasedFile.assertRetired(folder.resolve(name), LOADERS.get(name), key, comment);
    }

    @Test
    void aSectionWithoutValuesStaysOnceInAnyOrderOfTheSavers() throws IOException {
        List<String> sections = List.of("menu", "game-state", "vanish", "rank-display", "metrics", "update-check",
                "staff-mode", "essentials");
        List<String> old = new ArrayList<>();
        for (String section : sections) {
            old.addAll(List.of("# above " + section, section + ":", "  # below " + section, ""));
        }
        List<Consumer<Path>> savers = new ArrayList<>(CONFIG);
        for (int order = 0; order < 2 * CONFIG.size(); order++) {
            Collections.rotate(savers, 1);
            if (order == CONFIG.size()) {
                Collections.reverse(savers);
            }
            Path file = Files.write(folder.resolve("config.yml"), old);
            savers.forEach(saver -> saver.accept(file));
            CoreConfigComments.apply(file);
            List<String> saved = Files.readAllLines(file);
            for (String section : sections) {
                int key = saved.indexOf(section + ":");
                assertEquals(key, saved.lastIndexOf(section + ":"), section);
                assertTrue(saved.indexOf("# above " + section) > sectionBefore(saved, key), section);
                assertTrue(saved.indexOf("# above " + section) < key, section);
                assertTrue(saved.indexOf("  # below " + section) > key, section);
                assertEquals(key, sectionBefore(saved, saved.indexOf("  # below " + section)), section);
            }
            loadConfig(file);
            assertEquals(saved, Files.readAllLines(file));
        }
    }

    private static int sectionBefore(List<String> lines, int line) {
        return IntStream.range(0, line).filter(index -> lines.get(index).matches("[a-z].*")).max().orElse(-1);
    }

    private static void loadConfig(Path file) {
        CONFIG.forEach(saver -> saver.accept(file));
        CoreConfigComments.apply(file);
    }
}
