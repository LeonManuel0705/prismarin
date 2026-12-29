// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.shared.platform.StartFailure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlServerDirectoryTest {

    @TempDir
    Path directory;

    @Test
    void readsGroupsAndProperties() throws IOException {
        Path file = directory.resolve("servers.yml");
        Files.writeString(file, """
                servers:
                  bw-1:
                    display-name: "&cBedwars 1"
                    port: 25570
                    group: Bedwars
                    icon: RED_BED
                    description: "4x2 Teams"
                """);
        NetworkServer server = new YamlServerDirectory(file).byName("BW-1").orElseThrow();
        assertEquals("bedwars", server.group());
        assertEquals(Optional.of("RED_BED"), server.property("icon"));
        assertEquals(Optional.of("4x2 Teams"), server.property("description"));
        assertTrue(server.property("port").isEmpty());
    }

    @Test
    void legacyCategoriesMapToGroups() throws IOException {
        Path file = directory.resolve("servers.yml");
        Files.writeString(file, """
                servers:
                  lobby:
                    category: LOBBY
                  creative:
                    category: BUILD
                  other: {}
                """);
        YamlServerDirectory servers = new YamlServerDirectory(file);
        assertEquals(NetworkServer.GROUP_LOBBY, servers.byName("lobby").orElseThrow().group());
        assertEquals("build", servers.byName("creative").orElseThrow().group());
        assertEquals(NetworkServer.GROUP_DEFAULT, servers.byName("other").orElseThrow().group());
        assertEquals(1, servers.byGroup("LOBBY").size());
    }

    @Test
    void missingFileWithoutBundledDefaultsIsEmpty() {
        assertTrue(new YamlServerDirectory(directory.resolve("none.yml")).servers().isEmpty());
    }

    @Test
    void readsGroupDefinitions() throws IOException {
        Path file = directory.resolve("servers.yml");
        Files.writeString(file, """
                groups:
                  bedwars:
                    display-name: "&cBedwars"
                    icon: RED_BED
                servers:
                  bw-1:
                    group: bedwars
                """);
        YamlServerDirectory servers = new YamlServerDirectory(file);
        assertEquals(1, servers.groups().size());
        assertEquals("&cBedwars", servers.group("BEDWARS").orElseThrow().displayName());
        assertEquals(Optional.of("RED_BED"), servers.groups().getFirst().property("icon"));
    }

    @Test
    void aBrokenFileLeavesTheServersOfTheLastStart() throws IOException {
        Path file = directory.resolve("servers.yml");
        Files.writeString(file, "servers:\n  bw-1:\n    port: 25570\n");
        new YamlServerDirectory(file);
        Files.writeString(file, "servers: [");

        assertEquals(25570, new YamlServerDirectory(file).byName("bw-1").orElseThrow().port());
        assertEquals(25570, YamlServerDirectory.orDefaults(file).byName("bw-1").orElseThrow().port());
        assertEquals("servers: [", Files.readString(file));
    }

    @Test
    void aBrokenFileWithoutACopyStillAllowsAStart() throws IOException {
        Path file = directory.resolve("servers.yml");
        Files.writeString(file, "servers: [");

        assertThrows(StartFailure.class, () -> new YamlServerDirectory(file));
        assertNotNull(YamlServerDirectory.orDefaults(file).servers());
        assertEquals("servers: [", Files.readString(file));
    }
}
