// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.shared.skin.SkinTextures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NpcsFileTest {

    private static final String TEXTURE = SkinTextures.encode(
            "http://textures.minecraft.net/texture/1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d", false);

    @TempDir
    Path directory;

    @Test
    void placedNpcsSurviveARestart() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        NpcsFile npcs = NpcsFile.load(file);
        assertTrue(npcs.readable());
        assertTrue(npcs.npcs().isEmpty());
        assertEquals(NpcsFile.Settings.DEFAULT, npcs.settings());

        npcs.put(LobbyNpc.of("BedWars", new LobbyNpc.Position("lobby", 1.234, 64.5, -3.0, 90.0f, 10.0f))
                .withGroup("BedWars")
                .withName("&#EF4444BedWars")
                .withSkin(new LobbyNpc.Skin("Notch", TEXTURE, "c2lnbmF0dXJl"))
                .withEquipment("hand", "IRON_SWORD")
                .withPose("crouching")
                .withLookAtPlayers(false)
                .withLines("de", List.of("<b>%name%</b>", "%online% Spieler"))
                .withLines("en", List.of("<b>%name%</b>", "%online% players"))
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of("group: bedwars"))
                .withActions(LobbyNpcClick.LEFT_CLICK, List.of("message: &7Two teams of four")));
        npcs.put(LobbyNpc.of("selector", new LobbyNpc.Position("lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f))
                .withLines(List.of("Every game")));
        npcs.save();
        NpcsFile reloaded = NpcsFile.load(file);

        LobbyNpc npc = reloaded.npc("BEDWARS").orElseThrow();
        assertEquals("bedwars", npc.id());
        assertEquals(new LobbyNpc.Position("lobby", 1.23, 64.5, -3.0, 90.0f, 10.0f), npc.position());
        assertEquals("bedwars", npc.group());
        assertEquals("&#EF4444BedWars", npc.name());
        assertEquals(new LobbyNpc.Skin("Notch", TEXTURE, "c2lnbmF0dXJl"), npc.skin());
        assertEquals(Map.of("hand", "IRON_SWORD"), npc.equipment());
        assertEquals("crouching", npc.pose());
        assertFalse(npc.lookAtPlayers());
        assertEquals(List.of("<b>%name%</b>", "%online% players"), npc.lines().get("en"));
        assertEquals(List.of("group: bedwars"), npc.actionsFor(LobbyNpcClick.SHIFT_RIGHT_CLICK));
        assertEquals(List.of("message: &7Two teams of four"), npc.actionsFor(LobbyNpcClick.LEFT_CLICK));
        assertEquals(Map.of(LobbyNpc.EVERY_LANGUAGE, List.of("Every game")),
                reloaded.npc("selector").orElseThrow().lines());
        assertTrue(reloaded.warnings().isEmpty(), reloaded.warnings().toString());
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).startsWith("# NPCs in the lobby"));
        assertTrue(reloaded.remove("bedwars"));
        assertFalse(reloaded.remove("bedwars"));
    }

    @Test
    void aFreshFileGetsEveryDefaultWithComments() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        NpcsFile.load(file);
        String content = Files.readString(file, StandardCharsets.UTF_8);

        assertTrue(content.contains("refresh-seconds: 5"));
        assertTrue(content.contains("click-cooldown-millis: 500"));
        assertTrue(content.contains("fallback-entity: armor_stand"));
        assertTrue(content.contains("- lobby.npc.line.queue"));
        assertTrue(content.contains("npcs: {}"));
        assertTrue(content.contains("# Servers before 1.21.9 have no mannequins"));
        assertEquals(NpcsFile.Settings.DEFAULT, NpcsFile.load(file).settings());
    }

    @Test
    void brokenEntriesAreSkippedAndStayInTheFile() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                refresh-seconds: 0
                click-cooldown-millis: 50
                fallback-entity: "not a type!"
                look-at-players:
                  radius: 100
                hologram:
                  lines:
                    - lobby.npc.line.name
                  scale: 50
                  background: "#FF102030"
                npcs:
                  good:
                    world: lobby
                    x: 1
                    y: 64
                    z: 2
                    group: BedWars
                    skin: Notch
                    pose: dancing
                    equipment:
                      hat: DIAMOND_HELMET
                      hand: STICK
                    lines:
                      - "Plain line"
                    actions:
                      - player: spawn
                      - "teleport: somewhere"
                  "Has Space":
                    world: lobby
                    x: 0
                    y: 64
                    z: 0
                  no-world:
                    x: 0
                    y: 64
                    z: 0
                  clicks:
                    world: lobby
                    x: 0
                    y: 0
                    z: 0
                    skin:
                      value: "not a texture"
                    actions:
                      middle-click:
                        - "player: spawn"
                      shift-left:
                        - "menu: profile"
                    lines:
                      de:
                        - "Hallo"
                      default:
                        - "Hello"
                      "!!":
                        - "broken"
                  Good:
                    world: lobby
                    x: 0
                    y: 0
                    z: 0
                """, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);

        assertTrue(npcs.readable());
        assertEquals(List.of("good", "clicks"), npcs.npcs().stream().map(LobbyNpc::id).toList());
        NpcsFile.Settings settings = npcs.settings();
        assertEquals(1, settings.refreshSeconds());
        assertEquals(NpcClicks.MIN_COOLDOWN_MILLIS, settings.clickCooldownMillis());
        assertEquals(NpcBodyType.ARMOR_STAND, settings.fallbackEntity());
        assertEquals(32.0d, settings.lookRadius());
        assertEquals(List.of("lobby.npc.line.name"), settings.lines());
        assertEquals(10.0d, settings.display().scale());
        assertEquals(Optional.of(0xFF102030), settings.display().argb());

        LobbyNpc good = npcs.npc("good").orElseThrow();
        assertEquals("bedwars", good.group());
        assertTrue(good.skin().pending());
        assertEquals("Notch", good.skin().player());
        assertEquals(Map.of(LobbyNpc.EVERY_LANGUAGE, List.of("Plain line")), good.lines());
        assertEquals(List.of("player: spawn", "teleport: somewhere"), good.actionsFor(LobbyNpcClick.RIGHT_CLICK));
        assertEquals("STICK", good.equipment().get("hand"));

        LobbyNpc clicks = npcs.npc("clicks").orElseThrow();
        assertEquals(List.of("menu: profile"), clicks.actionsFor(LobbyNpcClick.SHIFT_LEFT_CLICK));
        assertEquals(List.of(), clicks.actionsFor(LobbyNpcClick.RIGHT_CLICK));
        assertEquals(Map.of("de", List.of("Hallo"), LobbyNpc.EVERY_LANGUAGE, List.of("Hello")), clicks.lines());

        List<String> warnings = npcs.warnings();
        for (String expected : List.of("fallback-entity", "npcs.good.pose", "npcs.good.equipment.hat",
                "npcs.good.actions", "npcs.Has Space", "npcs.no-world", "npcs.clicks.actions.middle-click",
                "npcs.clicks.lines.!!", "npcs.clicks.skin.value", "npcs.Good")) {
            assertTrue(warnings.stream().anyMatch(warning -> warning.startsWith(expected)), expected + " in "
                    + warnings);
        }

        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("Has Space"));
        assertTrue(content.contains("no-world:"));
        assertTrue(content.contains("teleport: somewhere"));
        NpcsFile again = NpcsFile.load(file);
        assertEquals(npcs.npcs(), again.npcs());
        assertTrue(again.warnings().stream().anyMatch(warning -> warning.startsWith("npcs.Has Space")));
        assertTrue(again.warnings().stream().anyMatch(warning -> warning.startsWith("npcs.good.actions")));
    }

    @Test
    void anUnreadableFileIsNeverOverwritten() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        String broken = "npcs:\n  bedwars: [unclosed\n";
        Files.writeString(file, broken, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);

        assertFalse(npcs.readable());
        assertFalse(npcs.problem().isBlank());
        assertTrue(npcs.npcs().isEmpty());
        assertEquals(1, npcs.warnings().size());
        assertThrows(IllegalStateException.class, npcs::save);
        assertEquals(broken, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void anNpcWithAMistypedYawOrPitchIsSkippedAndKeptAsWritten() throws IOException {
        for (String field : List.of("yaw", "pitch")) {
            Path file = directory.resolve(NpcsFile.FILE_NAME);
            Files.writeString(file, """
                    npcs:
                      arena:
                        world: lobby
                        x: 12
                        y: 64
                        z: 3
                        %s: "90,5"
                    """.formatted(field), StandardCharsets.UTF_8);

            NpcsFile npcs = NpcsFile.load(file);

            assertTrue(npcs.npc("arena").isEmpty(), field);
            assertTrue(npcs.taken("ARENA"), field);
            assertTrue(npcs.warnings().stream().anyMatch(warning -> warning.startsWith("npcs.arena")),
                    npcs.warnings().toString());
            assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains("90,5"), field);
        }
    }

    @Test
    void twoValidNpcsWithTheSameIdInOtherLettersStayInTheFileAcrossRestarts() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                npcs:
                  Arena:
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                    name: marker-one
                  arena:
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                    name: marker-two
                """, StandardCharsets.UTF_8);

        for (int start = 0; start < 3; start++) {
            NpcsFile npcs = NpcsFile.load(file);
            npcs.save();
            assertTrue(npcs.npc("arena").isEmpty(), "start " + start);
            String content = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(content.contains("marker-one") && content.contains("marker-two"), content);
            assertTrue(content.indexOf("marker-one") < content.indexOf("marker-two"), content);
        }
    }

    @Test
    void anIdWrittenOnceAsANumberAndOnceAsTextLeavesTheFileAlone() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        String written = """
                npcs:
                  1:
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                  '1':
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                """;
        Files.writeString(file, written, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);

        assertFalse(npcs.readable());
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void npcsWhoseIdsDifferOnlyInCaseAreBothKeptAsWritten() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                npcs:
                  Arena:
                    world: lobby
                    x: 12
                    y: 64
                    z: 3
                    name: first
                  arena:
                    world: lobby
                    x: 1
                    y: 64
                    z: 1
                    yaw: "90,5"
                    name: second
                """, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);
        npcs.save();

        assertTrue(npcs.npc("arena").isEmpty());
        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("first"), content);
        assertTrue(content.contains("second"), content);
    }

    @Test
    void anNpcWhoseCoordinatesAreNoNumbersIsSkippedInsteadOfStandingAtZero() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                npcs:
                  arena:
                    world: lobby
                    x: "12,5"
                    y: 64
                    z: 3
                """, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);

        assertTrue(npcs.npc("arena").isEmpty());
        assertTrue(npcs.warnings().stream().anyMatch(warning -> warning.startsWith("npcs.arena")),
                npcs.warnings().toString());
        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("12,5"), content);
        assertFalse(content.contains("NaN"), content);
        assertFalse(content.contains("pose: ''"), content);
    }

    @Test
    void aSettingThatIsNoNumberUsesTheDefaultAndStaysInTheFile() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                refresh-seconds: "10s"
                look-at-players:
                  radius: "8,5"
                """, StandardCharsets.UTF_8);

        NpcsFile npcs = NpcsFile.load(file);

        assertEquals(NpcsFile.DEFAULT_REFRESH_SECONDS, npcs.settings().refreshSeconds());
        assertEquals(NpcsFile.DEFAULT_LOOK_RADIUS, npcs.settings().lookRadius());
        assertEquals(List.of("refresh-seconds: '10s' is no whole number, using 5",
                "look-at-players.radius: '8,5' is no number, using 8.0"), npcs.warnings());
        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.contains("10s"), content);
        assertTrue(content.contains("8,5"), content);
        assertFalse(content.contains("refresh-seconds: 5"), content);
        assertEquals(npcs.warnings(), NpcsFile.load(file).warnings());
    }

    @Test
    void placingAnNpcReplacesASkippedEntryOfTheSameId() throws IOException {
        Path file = directory.resolve(NpcsFile.FILE_NAME);
        Files.writeString(file, """
                npcs:
                  arena:
                    world: ""
                """, StandardCharsets.UTF_8);
        NpcsFile npcs = NpcsFile.load(file);
        assertTrue(npcs.npc("arena").isEmpty());

        npcs.put(LobbyNpc.of("arena", new LobbyNpc.Position("lobby", 5.0, 70.0, 5.0, 180.0f, 0.0f)));
        npcs.save();

        NpcsFile reloaded = NpcsFile.load(file);
        assertEquals("lobby", reloaded.npc("arena").orElseThrow().position().world());
        assertTrue(reloaded.warnings().isEmpty(), reloaded.warnings().toString());
    }
}
