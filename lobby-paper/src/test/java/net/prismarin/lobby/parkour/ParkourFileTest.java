// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.lobby.api.ParkourGoal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParkourFileTest {

    @TempDir
    Path directory;

    @Test
    void freshFileWritesTheDefaultsWithComments() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);

        ParkourFile parkour = ParkourFile.load(file);

        assertTrue(parkour.readable());
        assertTrue(parkour.courses().isEmpty());
        assertEquals(List.of(), parkour.warnings());
        assertEquals(ParkourSettings.DEFAULT, parkour.settings());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("# Parkour courses in the lobby"));
        assertTrue(text.contains("timer-ticks: 4"));
        assertTrue(text.contains("# Written by /parkour."));
        assertTrue(text.contains("material: HEAVY_WEIGHTED_PRESSURE_PLATE"));
    }

    @Test
    void coursesSurviveARestart() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        ParkourFile parkour = ParkourFile.load(file);
        ParkourCourse course = ParkourCourse.create("Jungle", "lobby")
                .withStart(new ParkourPoint(10, 64, -3, 90.0f))
                .withCheckpoint(new ParkourPoint(12, 66, -3, 0.0f))
                .withCheckpoint(new ParkourPoint(14, 70, 1, -45.5f))
                .withFinish(new ParkourPoint(20, 72, 4, 0.0f))
                .withFallY(OptionalDouble.of(58.5));

        parkour.put(course);
        parkour.save();
        ParkourFile reloaded = ParkourFile.load(file);

        ParkourCourse loaded = reloaded.course("JUNGLE").orElseThrow();
        assertEquals(course, loaded);
        assertTrue(loaded.ready());
        assertEquals("parkour.jungle", loaded.bestTimeKey());
        assertEquals("parkour.jungle.completions", loaded.completionsKey());
        assertEquals(List.of(), reloaded.warnings());
    }

    @Test
    void namesAndHandWrittenRewardsStayAsTheyAre() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                courses:
                  tower:
                    name:
                      en: "<green>Tower"
                      de: "<green>Turm"
                    world: lobby
                    hologram: false
                    start:
                      x: 1
                      y: 70
                      z: 1
                    finish:
                      x: 5
                      y: 90
                      z: 5
                    rewards:
                      first:
                        currencies:
                          coins: 100
                        messages:
                        - "%success_prefix%First time!"
                        - "%success_prefix%Well done."
                      best:
                        xp: 25
                      best-cooldown-hours: 12
                      goals:
                        1m30s:
                          currencies:
                            coins: 20
                        45s:
                          currencies:
                            gems: 1
                        75500:
                          xp: 10
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);
        assertEquals(List.of(), parkour.warnings());
        parkour.put(parkour.course("tower").orElseThrow().withFallY(OptionalDouble.of(60.0)));
        parkour.save();
        ParkourCourse tower = ParkourFile.load(file).course("tower").orElseThrow();

        assertEquals("<green>Turm", tower.name().template(Locale.GERMAN));
        assertEquals("<green>Tower", tower.name().template(Locale.ENGLISH));
        assertTrue(tower.named());
        assertFalse(tower.hologram());
        assertEquals(Map.of("coins", 100L), tower.rewards().first().currencies());
        assertEquals(2, tower.rewards().first().messages().size());
        assertEquals(25L, tower.rewards().best().xp());
        assertEquals(Duration.ofHours(12), tower.rewards().bestCooldown());
        assertEquals(List.of(45_000L, 75_500L, 90_000L),
                tower.rewards().goals().stream().map(ParkourGoal::timeMillis).toList());
        assertEquals(Map.of("gems", 1L), tower.rewards().goals().getFirst().reward().currencies());
        assertEquals(OptionalDouble.of(60.0), tower.fallY());
        assertEquals(List.of(), tower.checkpoints());
    }

    @Test
    void brokenCoursesAreSkippedAndStayInTheFile() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                courses:
                  good:
                    world: lobby
                    start: {x: 0, y: 64, z: 0}
                    finish: {x: 0, y: 64, z: 9}
                  no-world:
                    start: {x: 0, y: 64, z: 0}
                  broken-checkpoint:
                    world: lobby
                    checkpoints:
                    - {x: 1, y: 65}
                  "Bad Id":
                    world: lobby
                  twice:
                    world: lobby
                    start: {x: 3, y: 64, z: 3}
                    finish: {x: 3, y: 64, z: 3}
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);

        assertEquals(List.of("good"), parkour.courses().stream().map(ParkourCourse::id).toList());
        assertEquals(8, parkour.warnings().size());
        assertTrue(parkour.taken("no-world"));
        assertTrue(parkour.course("no-world").isEmpty());
        parkour.put(ParkourCourse.create("fresh", "lobby"));
        parkour.save();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("no-world:"));
        assertTrue(text.contains("broken-checkpoint:"));
        assertTrue(text.contains("Bad Id"));
        assertTrue(text.contains("fresh:"));
        assertTrue(parkour.remove("no-world"));
        assertFalse(parkour.taken("no-world"));
    }

    @Test
    void aSkippedCourseIsWrittenBackAsItWas() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                courses:
                  typo:
                    world: lobby
                    start:
                      x: "12,5"
                      y: 64
                      z: 0
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);

        assertTrue(parkour.course("typo").isEmpty());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("12,5"), text);
        assertFalse(text.contains("NaN"), text);
    }

    @Test
    void anUnreadableFileIsLeftAlone() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        String broken = "courses:\n  jungle: [unclosed\n";
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);
        parkour.put(ParkourCourse.create("other", "lobby"));
        parkour.save();

        assertFalse(parkour.readable());
        assertEquals(1, parkour.warnings().size());
        assertTrue(parkour.warnings().getFirst().startsWith("parkour.yml could not be read"));
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void settingMistakesFallBackWithAWarning() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                timer-ticks: 99
                announce-records: false
                hologram:
                  height: 50
                items:
                  checkpoint:
                    slot: 12
                  restart:
                    slot: 5
                  leave:
                    slot: 5
                    enabled: true
                sounds:
                  start: "Not A Sound"
                  fall: ""
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);
        ParkourSettings settings = parkour.settings();

        assertEquals(4, parkour.warnings().size());
        assertEquals(20, settings.timerTicks());
        assertFalse(settings.announceRecords());
        assertEquals(10.0, settings.hologram().height());
        assertEquals(3, settings.items().getFirst().slot());
        assertEquals(ParkourSettings.DEFAULT_SOUNDS.get(ParkourSettings.START_SOUND),
                settings.sounds().get(ParkourSettings.START_SOUND));
        assertEquals(Optional.empty(), settings.sound(ParkourSettings.FALL_SOUND));
        assertEquals("entity.experience_orb.pickup",
                settings.sound(ParkourSettings.CHECKPOINT_SOUND).orElseThrow().key());
        assertEquals(List.of("items: slot 5 is used by restart, leave, the last one wins"),
                ParkourFile.load(file).warnings());
    }

    @Test
    void aSettingThatIsNoNumberUsesTheDefaultAndStaysInTheFile() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                timer-ticks: fast
                hologram:
                  height: "2,5"
                items:
                  restart:
                    slot: four
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);
        parkour.put(ParkourCourse.create("fresh", "lobby"));
        parkour.save();

        ParkourSettings settings = parkour.settings();
        assertEquals(ParkourSettings.DEFAULT_TIMER_TICKS, settings.timerTicks());
        assertEquals(ParkourSettings.Hologram.DEFAULT.height(), settings.hologram().height());
        assertEquals(ParkourSettings.DEFAULT_ITEMS.get(1).slot(), settings.items().get(1).slot());
        assertEquals(List.of("timer-ticks: 'fast' is no whole number, using 4",
                "hologram.height: '2,5' is no number, using 2.0",
                "items.restart.slot: 'four' is no whole number, using 4"), parkour.warnings());
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("timer-ticks: fast"), text);
        assertTrue(text.contains("2,5"), text);
        assertTrue(text.contains("slot: four"), text);
        assertEquals(parkour.warnings(), ParkourFile.load(file).warnings());
    }

    @Test
    void removedCoursesLeaveTheFile() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        ParkourFile parkour = ParkourFile.load(file);
        parkour.put(new ParkourCourse("named", NoticeText.of("Named"), "lobby", Optional.empty(), List.of(),
                Optional.empty(), OptionalDouble.empty(), true, ParkourRewards.NONE));
        parkour.save();

        assertTrue(parkour.remove("NAMED"));
        assertFalse(parkour.remove("named"));
        parkour.save();

        assertTrue(ParkourFile.load(file).courses().isEmpty());
    }

    @Test
    void rewardMistakesAreLeftOutWithAWarning() throws IOException {
        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                courses:
                  tower:
                    world: lobby
                    start: {x: 1, y: 70, z: 1}
                    finish: {x: 5, y: 90, z: 5}
                    rewards:
                      best-cooldown-hours: 0
                      goals:
                        soon:
                          xp: 5
                        90s:
                          xp: 5
                        1m30s:
                          xp: 6
                        2m: {}
                        500:
                          xp: 1
                """, StandardCharsets.UTF_8);

        ParkourFile parkour = ParkourFile.load(file);
        ParkourRewards rewards = parkour.course("tower").orElseThrow().rewards();

        assertEquals(ParkourRewards.DEFAULT_BEST_COOLDOWN, rewards.bestCooldown());
        assertEquals(List.of(500L, 90_000L), rewards.goals().stream().map(ParkourGoal::timeMillis).toList());
        assertEquals(5L, rewards.goals().getLast().reward().xp());
        assertEquals(5, parkour.warnings().size());
        assertTrue(parkour.warnings().stream().anyMatch(warning -> warning.contains("'soon' is no time")));
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("soon:"));
    }

    @Test
    void blockedEffectsAreReadAndChecked() throws IOException {
        Path fresh = directory.resolve("fresh.yml");
        assertEquals(ParkourEffects.DEFAULT_BLOCKED, ParkourFile.load(fresh).settings().blockedEffects());
        assertTrue(Files.readString(fresh, StandardCharsets.UTF_8).contains("- jump_boost"));

        Path file = directory.resolve(ParkourFile.FILE_NAME);
        Files.writeString(file, """
                blocked-effects:
                - minecraft:JUMP_BOOST
                - speed
                - jump_boost
                - "Not An Effect!"
                """, StandardCharsets.UTF_8);
        ParkourFile custom = ParkourFile.load(file);
        assertEquals(List.of("jump_boost", "speed"), custom.settings().blockedEffects());
        assertEquals(1, custom.warnings().size());

        Files.writeString(file, "blocked-effects: jump_boost\n", StandardCharsets.UTF_8);
        ParkourFile single = ParkourFile.load(file);
        assertEquals(ParkourEffects.DEFAULT_BLOCKED, single.settings().blockedEffects());
        assertEquals(1, single.warnings().size());
    }
}
