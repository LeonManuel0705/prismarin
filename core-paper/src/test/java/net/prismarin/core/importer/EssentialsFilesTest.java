// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EssentialsFilesTest {

    private static final UUID ALEX = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");

    @TempDir
    Path directory;

    private EssentialsFolder folder;
    private EssentialsFiles files;

    @BeforeEach
    void setUp() {
        folder = new EssentialsFolder(directory);
        files = folder.files();
    }

    @Test
    void homesAreReadWithTheirOwner() {
        folder.user(ALEX, EssentialsFolder.home("home", 10.5), EssentialsFolder.home("farm", "world_nether", "", -3));

        EssentialsFiles.UserFile user = user();

        assertEquals(Optional.of(ALEX), user.owner());
        assertEquals(ALEX + " (Alex)", user.label());
        assertEquals(List.of(), user.problems());
        assertEquals(Map.of("home", new EssentialsFiles.Place(EssentialsFolder.WORLD.toString(), "world", 10.5, 64, 0.5,
                90f, -10f), "farm", new EssentialsFiles.Place("world_nether", "", -3, 64, 0.5, 90f, -10f)),
                homes(user));
    }

    @Test
    void homeNamesThatLookLikeYamlValuesSurvive() {
        folder.user(ALEX, EssentialsFolder.home("'yes'", 1), EssentialsFolder.home("'on'", 2),
                EssentialsFolder.home("'123'", 3), EssentialsFolder.home("7", 4));

        assertEquals(List.of("123", "7", "on", "yes"), homes(user()).keySet().stream().sorted().toList());
    }

    @Test
    void oneBrokenHomeDoesNotStopTheOthers() {
        String place = "    world: world\n    y: 64\n    z: 0\n";
        folder.user(ALEX, EssentialsFolder.home("good", 1),
                "  missing:\n" + place,
                "  nan:\n" + place + "    x: .NaN\n",
                "  text:\n" + place + "    x: east\n",
                "  far:\n" + place + "    x: 1.0E9\n",
                "  nowhere:\n    x: 1\n    y: 2\n    z: 3\n",
                "  word: hello\n");

        EssentialsFiles.UserFile user = user();

        assertEquals(Set.of("good"), homes(user).keySet());
        assertEquals(List.of("far", "missing", "nan", "nowhere", "text", "word"), user.problems().stream()
                .map(EssentialsFiles.Problem::entry).sorted().toList());
        assertTrue(user.problems().stream().allMatch(problem -> problem.reason()
                .equals(EssentialsFiles.BROKEN_PLACE)));
    }

    @Test
    void aBrokenRotationLooksStraightAhead() {
        folder.user(ALEX, "  home:\n    world: world\n    x: 1\n    y: '64.5'\n    z: 3\n    yaw: .NaN\n");

        assertEquals(new EssentialsFiles.Place("world", "", 1, 64.5, 3, 0f, 0f), homes(user()).get("home"));
    }

    @Test
    void npcsHaveNoHomes() {
        folder.write("userdata/" + ALEX + ".yml", "npc: true\nhomes:\n" + EssentialsFolder.home("home", 1));

        assertEquals(new EssentialsFiles.UserFile(Optional.of(ALEX), "", List.of(), List.of()), user());
    }

    @Test
    void unreadableFilesAndForeignNamesAreReported() {
        folder.write("userdata/" + ALEX + ".yml", "homes: [\n");
        assertEquals(1, user().problems().size());
        assertTrue(user().problems().getFirst().reason().startsWith("the file cannot be read"));

        EssentialsFiles.UserFile foreign = files.user(Path.of("backup.yml"));
        assertEquals(Optional.empty(), foreign.owner());
        assertEquals("the file name is no player id", foreign.problems().getFirst().reason());

        folder.write("userdata/" + ALEX + ".yml", "homes: none\n");
        assertEquals("homes is no list of homes", user().problems().getFirst().reason());
    }

    @Test
    void theOldHomeLayoutIsNamed() {
        folder.write("userdata/" + ALEX + ".yml", "home:\n  worlds:\n    world:\n      world: world\n      x: 1\n");

        assertEquals("the homes are in the old format, start a current EssentialsX once",
                user().problems().getFirst().reason());
    }

    @Test
    void emptyAndMissingFilesAreNoProblem() {
        folder.write("userdata/" + ALEX + ".yml", "");

        assertEquals(List.of(), user().homes());
        assertEquals(List.of(), user().problems());
        EssentialsFiles missing = new EssentialsFiles(directory.resolve("nothing"));
        assertFalse(missing.present());
        assertEquals(List.of(), missing.users());
        assertEquals(List.of(), missing.warps().warps());
        assertEquals(Optional.empty(), missing.spawn().spawn());
        assertEquals(EssentialsFiles.WarpPermissions.UNKNOWN, missing.warpPermissions());
    }

    @Test
    void warpsAreReadWithTheirRealName() {
        folder.warp("PvP Arena", EssentialsFolder.WORLD, "world", 5)
                .write("warps/unnamed.yml", EssentialsFolder.place("", "world", "", 1))
                .write("warps/nowhere.yml", "name: nowhere\n")
                .write("warps/z_twice.yml", EssentialsFolder.place("", "world", "", 1) + "name: pvp arena\n")
                .write("warps/broken.yml", "name: [\n")
                .write("warps/readme.txt", "name: text\n");

        EssentialsFiles.WarpFiles warps = files.warps();

        assertEquals(1, warps.warps().size());
        EssentialsFiles.WarpEntry arena = warps.warps().getFirst();
        assertEquals("PvP Arena", arena.name());
        assertEquals("pvp arena", arena.key());
        assertEquals(Optional.of(EssentialsFolder.HUB), arena.owner());
        assertEquals(5, arena.place().x());
        assertEquals(List.of("broken.yml", "nowhere", "pvp arena", "unnamed.yml"), warps.problems().stream()
                .map(EssentialsFiles.Problem::entry).sorted().toList());
    }

    @Test
    void perWarpPermissionsAreOnlyOffWhenTheConfigSaysSo() {
        assertEquals(EssentialsFiles.WarpPermissions.UNKNOWN, files.warpPermissions());
        assertEquals(EssentialsFiles.WarpPermissions.ON, folder.warpPermissions(true).files().warpPermissions());
        assertEquals(EssentialsFiles.WarpPermissions.OFF, folder.warpPermissions(false).files().warpPermissions());
        assertEquals(EssentialsFiles.WarpPermissions.OFF, config("ops-name-color: '4'\n"));
        assertEquals(EssentialsFiles.WarpPermissions.ON, config("per-warp-permission: yes\n"));
        assertEquals(EssentialsFiles.WarpPermissions.UNKNOWN, config("per-warp-permission: maybe\n"));
        assertEquals(EssentialsFiles.WarpPermissions.UNKNOWN, config("per-warp-permission: [\n"));
    }

    @Test
    void onlyTheDefaultSpawnCounts() {
        folder.write("spawn.yml", "spawns:\n  vip:\n" + EssentialsFolder.place("    ", "world", "", 1)
                + "  default:\n" + EssentialsFolder.place("    ", EssentialsFolder.HUB.toString(), "spawn", 7));

        EssentialsFiles.SpawnFile spawn = files.spawn();

        assertEquals(Optional.of(7.0), spawn.spawn().map(EssentialsFiles.Place::x));
        assertFalse(spawn.broken());
        assertEquals(List.of(new EssentialsFiles.Problem("vip", "only the default spawn is imported")),
                spawn.problems());
    }

    @Test
    void aBrokenSpawnIsNotTheSameAsNoSpawn() {
        assertFalse(files.spawn().broken());

        folder.write("spawn.yml", "spawns:\n  default:\n    world: world\n    x: .NaN\n    y: 1\n    z: 1\n");
        assertTrue(files.spawn().broken());

        folder.write("spawn.yml", "spawns: [\n");
        assertTrue(files.spawn().broken());
        assertEquals("spawn.yml", files.spawn().problems().getFirst().entry());
    }

    private EssentialsFiles.WarpPermissions config(String text) {
        return folder.write("config.yml", text).files().warpPermissions();
    }

    private EssentialsFiles.UserFile user() {
        return files.user(files.users().getFirst());
    }

    private static Map<String, EssentialsFiles.Place> homes(EssentialsFiles.UserFile user) {
        return user.homes().stream().collect(Collectors.toMap(EssentialsFiles.HomeEntry::name,
                EssentialsFiles.HomeEntry::place));
    }
}
