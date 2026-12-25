// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.leaderboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.prismarin.api.stats.StatPeriod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeaderboardsFileTest {

    @TempDir
    Path directory;

    @Test
    void placedBoardsSurviveARestart() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        LeaderboardsFile boards = LeaderboardsFile.load(file);
        assertTrue(boards.boards().isEmpty());

        boards.put(new LeaderboardBoard("Wins", "bedwars.wins", StatPeriod.WEEKLY, 10, "world", 1.234, 64.5, -3.0,
                90.0f, "", ""));
        boards.save();
        LeaderboardsFile reloaded = LeaderboardsFile.load(file);

        LeaderboardBoard board = reloaded.board("WINS").orElseThrow();
        assertEquals("wins", board.id());
        assertEquals(StatPeriod.WEEKLY, board.period());
        assertEquals(1.23, board.x());
        assertEquals(90.0f, board.yaw());
        assertEquals(LeaderboardsFile.DEFAULT_REFRESH_SECONDS, reloaded.refreshSeconds());
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).startsWith("# Leaderboards in the lobby"));
        assertTrue(reloaded.remove("wins"));
        assertFalse(reloaded.remove("wins"));
    }

    @Test
    void brokenEntriesAreSkippedWithAWarning() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                refresh-seconds: 1
                display:
                  billboard: fixed
                  background: "#FF102030"
                  scale: 50
                boards:
                  good:
                    stat: votes
                    period: monthly
                    size: 99
                    world: lobby
                  bad:
                    stat: "no key"
                    world: lobby
                  "Has Space":
                    stat: votes
                    world: lobby
                """, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);

        assertEquals(List.of("good"), boards.boards().stream().map(LeaderboardBoard::id).toList());
        assertEquals(LeaderboardBoard.MAX_SIZE, boards.board("good").orElseThrow().size());
        assertEquals(2, boards.warnings().size());
        assertEquals(5, boards.refreshSeconds());
        assertEquals("fixed", boards.display().billboard());
        assertEquals(10.0d, boards.display().scale());
        assertEquals(Optional.of(0xFF102030), boards.display().argb());
    }

    @Test
    void anUnreadableFileIsNeverOverwritten() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        String broken = """
                boards:
                  good: [unclosed
                """;
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);

        assertFalse(boards.readable());
        assertTrue(boards.boards().isEmpty());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
        assertThrows(IllegalStateException.class, boards::save);
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void skippedBoardsStayInTheFileWhenOthersAreSaved() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                boards:
                  good:
                    stat: votes
                    world: lobby
                  bad:
                    stat: "no key"
                    world: lobby
                """, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);
        boards.put(new LeaderboardBoard("fresh", "votes", StatPeriod.ALL_TIME, 10, "lobby", 1.0, 64.0, 1.0, 0.0f,
                "", ""));
        boards.save();
        LeaderboardsFile reloaded = LeaderboardsFile.load(file);

        assertEquals(List.of("good", "fresh"), reloaded.boards().stream().map(LeaderboardBoard::id).toList());
        assertEquals(1, reloaded.warnings().size());
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("no key"));
    }

    @Test
    void aBoardWithCapitalLettersKeepsTheNotesOfTheOwner() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                boards:
                  # by the gate
                  Wins:
                    # all modes
                    stat: votes
                    world: lobby # the old one
                """, StandardCharsets.UTF_8);

        LeaderboardsFile.load(file);

        String text = String.join("\n", Files.readAllLines(file, StandardCharsets.UTF_8));
        assertTrue(text.contains("  # by the gate\n  wins:\n    # all modes\n    stat: votes\n"), text);
        assertTrue(text.contains("    world: lobby # the old one\n"), text);
    }

    @Test
    void aSkippedBoardIsWrittenBackWithoutFilledInDefaults() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                boards:
                  bad:
                    stat: "no key"
                """, StandardCharsets.UTF_8);

        LeaderboardsFile.load(file);

        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("no key"), text);
        assertFalse(text.contains("period:"), text);
        assertFalse(text.contains("world:"), text);
    }

    @Test
    void aBoardWithAMistypedSizeOrYawIsSkippedAndKeptAsWritten() throws IOException {
        for (String field : List.of("size: \"1O\"", "yaw: \"90,5\"")) {
            Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
            Files.writeString(file, """
                    boards:
                      wins:
                        stat: votes
                        world: lobby
                        x: 12
                        y: 64
                        z: 3
                        %s
                    """.formatted(field), StandardCharsets.UTF_8);

            LeaderboardsFile boards = LeaderboardsFile.load(file);

            assertTrue(boards.board("wins").isEmpty(), field);
            assertTrue(boards.taken("wins"), field);
            assertTrue(boards.warnings().stream().anyMatch(warning -> warning.startsWith("boards.wins")),
                    boards.warnings().toString());
            String content = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(content.contains(field.substring(field.indexOf('"') + 1, field.lastIndexOf('"'))), content);
        }
    }

    @Test
    void twoValidBoardsWithTheSameIdInOtherLettersStayInTheFileAcrossRestarts() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                boards:
                  Wins:
                    stat: votes
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                    title: marker-one
                  wins:
                    stat: votes
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                    title: marker-two
                """, StandardCharsets.UTF_8);

        for (int start = 0; start < 3; start++) {
            LeaderboardsFile boards = LeaderboardsFile.load(file);
            boards.save();
            assertTrue(boards.board("wins").isEmpty(), "start " + start);
            String content = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(content.contains("marker-one") && content.contains("marker-two"), content);
            assertTrue(content.indexOf("marker-one") < content.indexOf("marker-two"), content);
        }
    }

    @Test
    void anIdWrittenOnceAsANumberAndOnceAsTextLeavesTheFileAlone() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        String written = """
                boards:
                  1:
                    stat: votes
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                  '1':
                    stat: votes
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                """;
        Files.writeString(file, written, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);

        assertFalse(boards.readable());
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void boardsWhoseIdsDifferOnlyInCaseAreBothKeptAsWritten() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                boards:
                  Wins:
                    stat: votes
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                    title: first
                  wins:
                    stat: votes
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                    size: "1O"
                    title: second
                """, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);
        boards.save();

        assertTrue(boards.board("wins").isEmpty());
        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("first"), content);
        assertTrue(content.contains("second"), content);
    }

    @Test
    void aBoardWhoseCoordinatesAreNoNumbersIsSkippedInsteadOfStandingAtZero() throws IOException {
        Path file = directory.resolve(LeaderboardsFile.FILE_NAME);
        Files.writeString(file, """
                refresh-seconds: "10s"
                boards:
                  wins:
                    stat: votes
                    world: lobby
                    x: "12,5"
                    y: 64
                    z: 3
                """, StandardCharsets.UTF_8);

        LeaderboardsFile boards = LeaderboardsFile.load(file);

        assertTrue(boards.board("wins").isEmpty());
        assertEquals(LeaderboardsFile.DEFAULT_REFRESH_SECONDS, boards.refreshSeconds());
        assertTrue(boards.warnings().stream().anyMatch(warning -> warning.startsWith("boards.wins")),
                boards.warnings().toString());
        assertTrue(boards.warnings().contains("refresh-seconds: '10s' is no whole number, using 30"),
                boards.warnings().toString());
        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("12,5"), content);
        assertTrue(content.contains("10s"), content);
        assertFalse(content.contains("NaN"), content);
        assertFalse(content.contains("period:"), content);
        assertEquals(boards.warnings(), LeaderboardsFile.load(file).warnings());
    }

    @Test
    void backgroundsParseAsArgb() {
        assertEquals(Optional.of(0xFF112233), display("#112233").argb());
        assertEquals(Optional.of(0x40112233), display("#40112233").argb());
        assertEquals(Optional.of(0), display("none").argb());
        assertEquals(Optional.empty(), display("default").argb());
        assertEquals(Optional.empty(), display("red").argb());
    }

    @Test
    void idsAreChecked() {
        assertTrue(LeaderboardBoard.validId("top-wins-2"));
        assertFalse(LeaderboardBoard.validId("-wins"));
        assertFalse(LeaderboardBoard.validId("with space"));
        assertThrows(IllegalArgumentException.class, () -> new LeaderboardBoard("x y", "votes", null, 5, "w", 0, 0, 0,
                0.0f, null, null));
    }

    private static LeaderboardsFile.Display display(String background) {
        return new LeaderboardsFile.Display("center", background, true, 250, 1.0);
    }
}
