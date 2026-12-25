// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.prismarin.api.playtime.ActivityKind;
import net.prismarin.api.playtime.PlaytimeMilestone;
import net.prismarin.api.reward.Reward;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlaytimeSettingsTest {

    @TempDir
    Path directory;

    @Test
    void theFirstStartWritesCommentedDefaults() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(60, settings.intervalSeconds());
        assertEquals(5, settings.afkMinutes());
        assertEquals(300_000L, settings.afkMillis());
        assertTrue(settings.perGroup());
        assertEquals(PlaytimeSettings.Activity.DEFAULT, settings.activity());
        assertEquals(2, settings.activity().required());
        assertEquals(15, settings.activity().lookDegrees());
        assertEquals(PlaytimeSettings.Breaks.DEFAULT, settings.breaks());
        assertEquals(List.of(120L, 180L, 240L), List.copyOf(settings.breaks().reminders().keySet()));
        assertEquals(PlaytimeSettings.AutoKick.DEFAULT, settings.kick());
        assertEquals(List.of(60, 120, 180, 240), settings.kick().options());
        assertEquals(3, settings.topGroups());
        assertEquals(List.of(1L, 10L, 50L, 100L), settings.milestones().stream().map(PlaytimeMilestone::hours)
                .toList());
        assertEquals(List.of(100L, 500L, 1_500L, 3_000L), settings.milestones().stream()
                .map(milestone -> milestone.reward().currencies().get("coins")).toList());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("# Playtime of every player."), text);
        assertTrue(text.contains("interval-seconds: 60"));
        assertTrue(text.contains("# A player counts as active while at least activity.required different kinds"));
        assertTrue(text.contains("playtime.break.strong"), text);
        assertTrue(text.contains("counts: streak"));
        assertTrue(text.contains("# Rewards when the total playtime of a player reaches this many hours."));
        assertEquals(settings, PlaytimeSettings.load(file, "coins"));
        assertEquals(settings, PlaytimeSettings.defaults("coins"));
    }

    @Test
    void theDefaultMilestonesPayInThePrimaryCurrency() {
        PlaytimeSettings settings = PlaytimeSettings.load(directory.resolve(PlaytimeSettings.FILE_NAME), "Tokens");

        assertEquals(Map.of("tokens", 100L), settings.milestones().getFirst().reward().currencies());
    }

    @Test
    void ownValuesAreRead() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, """
                interval-seconds: 120
                afk-minutes: 0
                per-group: false
                activity:
                  required: 3
                  look-degrees: 30
                  keys: false
                  clicks: false
                breaks:
                  enabled: false
                  pause-minutes: 20
                  reminders:
                    "90": "<red>Pause!</red>"
                  repeat-minutes: 0
                auto-kick:
                  counts: today
                  options: [30, 90, 30]
                  warning-minutes: 0
                  wait-for-round: false
                command:
                  top-groups: 0
                milestones:
                  "200":
                    xp: 50
                  "2":
                    levels: 1
                    commands:
                      - "say %player% played %hours% hours"
                    message:
                      en: "Two hours"
                      de: "Zwei Stunden"
                    custom:
                      cosmetic: angel-wings
                """, StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(120, settings.intervalSeconds());
        assertEquals(0, settings.afkMinutes());
        assertEquals(0L, settings.afkMillis());
        assertFalse(settings.perGroup());
        assertEquals(new PlaytimeSettings.Activity(3, 30, EnumSet.of(ActivityKind.LOOK, ActivityKind.CHAT,
                ActivityKind.COMMANDS)), settings.activity());
        assertEquals(new PlaytimeSettings.Breaks(false, 20, Map.of(90L, "<red>Pause!</red>"), 0), settings.breaks());
        assertEquals(new PlaytimeSettings.AutoKick(true, PlaytimeSettings.Basis.TODAY, List.of(30, 90), 0, false),
                settings.kick());
        assertEquals(0, settings.topGroups());
        assertEquals(List.of(2L, 200L), settings.milestones().stream().map(PlaytimeMilestone::hours).toList());
        Reward two = settings.milestones().getFirst().reward();
        assertEquals(1, two.levels());
        assertEquals(List.of("say %player% played %hours% hours"), two.commands());
        assertEquals("Zwei Stunden", two.messages().getFirst().template(Locale.GERMAN));
        assertEquals(Map.of("cosmetic", "angel-wings"), two.custom());
        assertEquals(50L, settings.milestones().getLast().reward().xp());
    }

    @Test
    void mistakesAreReportedAndReplaced() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, """
                interval-seconds: 2
                afk-minutes: soon
                command:
                  top-groups: 99
                milestones:
                  zero:
                    xp: 1
                  "0":
                    xp: 1
                  "1.5":
                    xp: 1
                  "3":
                    currencies:
                      coins: -5
                """, StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(7, settings.problems().size(), settings.problems().toString());
        assertEquals(PlaytimeSettings.Activity.DEFAULT, settings.activity());
        assertEquals(PlaytimeSettings.MIN_INTERVAL, settings.intervalSeconds());
        assertEquals(PlaytimeSettings.DEFAULT_AFK_MINUTES, settings.afkMinutes());
        assertEquals(PlaytimeSettings.MAX_TOP_GROUPS, settings.topGroups());
        assertEquals(List.of(3L), settings.milestones().stream().map(PlaytimeMilestone::hours).toList());
        assertTrue(settings.milestones().getFirst().reward().isEmpty());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaultsAndStaysUntouched() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        String broken = "interval-seconds: [60\nmilestones: {\n";
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith(PlaytimeSettings.FILE_NAME + " could not be read"));
        assertEquals(60, settings.intervalSeconds());
        assertEquals(4, settings.milestones().size());
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void emptyMilestonesStayOff() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, "milestones: {}\n", StandardCharsets.UTF_8);

        PlaytimeSettings first = PlaytimeSettings.load(file, "coins");
        PlaytimeSettings second = PlaytimeSettings.load(file, "coins");

        assertTrue(first.milestones().isEmpty());
        assertTrue(second.milestones().isEmpty());
        assertTrue(second.problems().isEmpty(), second.problems().toString());
    }

    @Test
    void aListInsteadOfMilestonesIsReported() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, "milestones:\n  - 5\n", StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith("milestones must be a section"));
        assertTrue(settings.milestones().isEmpty());
    }

    @Test
    void theOldActivityNamesAreTakenOverOnce() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, """
                count-afk: true
                activity:
                  move: false
                  look: true
                  interact: false
                """, StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith("count-afk: true was removed"));
        assertTrue(PlaytimeSettings.load(file, "coins").problems().isEmpty());
        assertFalse(settings.activity().counts(ActivityKind.KEYS));
        assertFalse(settings.activity().counts(ActivityKind.CLICKS));
        assertTrue(settings.activity().counts(ActivityKind.LOOK));
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertFalse(text.contains("count-afk"), text);
        assertFalse(text.contains("move:"), text);
        assertFalse(text.contains("interact:"), text);
        assertTrue(text.contains("keys: false"), text);
        assertTrue(text.contains("clicks: false"), text);
    }

    @Test
    void wrongBreakAndKickValuesAreReported() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, """
                activity:
                  required: 9
                  look-degrees: 400
                breaks:
                  pause-minutes: 0
                  reminders:
                    soon: playtime.break.gentle
                    "60": ""
                auto-kick:
                  counts: forever
                  options: [0, 1, 2, 3, 4, 5, 6, 7, 8, 9]
                """, StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(9, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().stream().anyMatch(problem -> problem.startsWith("interval-seconds 60")));
        assertEquals(5, settings.activity().required());
        assertEquals(180, settings.activity().lookDegrees());
        assertEquals(1, settings.breaks().pauseMinutes());
        assertTrue(settings.breaks().reminders().isEmpty());
        assertEquals(PlaytimeSettings.Basis.STREAK, settings.kick().counts());
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8), settings.kick().options());
    }

    @Test
    void anEmptyOptionListHidesTheAutoKick() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, "auto-kick:\n  options: []\nbreaks:\n  reminders: {}\n", StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertFalse(settings.kick().offered());
        assertTrue(settings.breaks().reminders().isEmpty());
    }

    @Test
    void anIntervalAsLongAsTheBreakIsReported() throws IOException {
        Path file = directory.resolve(PlaytimeSettings.FILE_NAME);
        Files.writeString(file, "interval-seconds: 600\nbreaks:\n  pause-minutes: 5\n", StandardCharsets.UTF_8);

        PlaytimeSettings settings = PlaytimeSettings.load(file, "coins");

        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertTrue(settings.problems().getFirst().startsWith("interval-seconds 600 is not clearly shorter"));
    }
}
