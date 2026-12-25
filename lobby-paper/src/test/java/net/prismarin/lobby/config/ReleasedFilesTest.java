// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.prismarin.lobby.leaderboard.LeaderboardsFile;
import net.prismarin.shared.config.ReleasedFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ReleasedFilesTest {

    private static final Map<String, Consumer<Path>> LOADERS = Map.of(
            "config.yml", file -> LobbySettings.load(file, "world"),
            "leaderboards.yml", LeaderboardsFile::load);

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
        new ReleasedFile(folder, name, LOADERS.get(name)).assertNotesStay("none");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', textBlock = """
            config.yml; custom-items; \
            'menu: navigator|lobbies|profile|languages|friends|party|nick', 'server: <name>', 'group: <group>',
            config.yml; head; \
            Lore of the profile head item, line by line: currencies, 'currency: <id>', level, rank, empty
            config.yml; action-row; \
            Row of language, friends and party. Use the same number as entry-row for one shared row.
            config.yml; entries; \
            friends and party show up when the PRISMARIN proxy has the friends or party module on.
            """)
    void commentsOfOlderReleasesLeave(String name, String key, String comment) throws IOException {
        ReleasedFile.assertRetired(folder.resolve(name), LOADERS.get(name), key, comment);
    }
}
