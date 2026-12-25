// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyConfigCodecTest {

    @TempDir
    Path directory;

    @Test
    void loadWritesDefaultsWhenFileMissing() {
        Path file = directory.resolve("proxy.yml");
        ProxyConfig config = ProxyConfigCodec.load(file);
        assertTrue(Files.exists(file));
        assertEquals("lobby", config.lobbyServer());
        assertEquals(200, config.maxPlayers());
        assertEquals("Maintenance", config.maintenanceVersionName());
        assertTrue(config.motdLine1().contains("%brand%"));
        assertTrue(config.motdLine2().contains("Lobby, games"));
        assertEquals(Optional.empty(), ProxyConfigCodec.legacySwitch(file));
        assertEquals(config, ProxyConfigCodec.load(file));
    }

    @Test
    void onlyANewFileShowsAndExplainsTheEnd() throws IOException {
        Path created = directory.resolve("proxy.yml");
        assertTrue(ProxyConfigCodec.load(created).maintenanceMotdLine2().contains("%end_relative%"));
        List<String> lines = Files.readAllLines(created);
        assertTrue(lines.stream().anyMatch(line -> line.contains("line2:")
                && line.endsWith("back in %end_relative%</gray>")), lines.toString());
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("  # %end% is the end")), lines.toString());

        Path existing = directory.resolve("existing.yml");
        String text = lines.stream().filter(line -> !line.contains("# %end%") && !line.contains("# %reason%")
                        && !line.contains("# separator such as"))
                .map(line -> line.replace("in %end_relative%", "soon")).collect(Collectors.joining("\n", "", "\n"));
        Files.writeString(existing, text);
        assertTrue(ProxyConfigCodec.load(existing).maintenanceMotdLine2().endsWith("back soon</gray>"));
        assertEquals(text, Files.readString(existing));
    }

    @Test
    void aFileOf11LosesOnlyTheSwitchAndTheOldComments() throws IOException {
        Path file = directory.resolve("proxy.yml");
        Files.writeString(file, """
                # Proxy settings of PRISMARIN. /maintenance on|off writes this file, so keep your own notes elsewhere.
                #
                # Every text accepts MiniMessage tags such as <red>, <bold> or <gradient:#22D3EE:#2DD4BF>,
                # classic colour codes such as &a, &l or &r, and hex colours written as &#22D3EE or <#22D3EE>.
                # Placeholders are written as %name%, for example %player%, %brand% or %brand_prefix%.

                # Two lines in the server list.
                motd:
                  line1: "one"
                  line2: "two"

                # While enabled only players with prismarin.maintenance.bypass can join.
                maintenance:
                  enabled: true
                  motd:
                    line1: "three"
                    line2: "four"
                  version-name: "Closed"
                max-players: 77
                lobby-server: "hub"
                """);
        ProxyConfig config = ProxyConfigCodec.load(file);

        assertEquals(new ProxyConfig("one", "two", "three", "four", "Closed", 77, "hub"), config);
        assertEquals(Optional.of(true), ProxyConfigCodec.legacySwitch(file));

        ProxyConfigCodec.dropLegacySwitch(file);

        assertEquals(Optional.empty(), ProxyConfigCodec.legacySwitch(file));
        assertEquals(config, ProxyConfigCodec.load(file));
        List<String> lines = Files.readAllLines(file);
        assertTrue(lines.getFirst().contains("see maintenance.yml"), lines.getFirst());
        assertFalse(lines.stream().anyMatch(line -> line.contains("/maintenance on|off writes")
                || line.contains("While enabled") || line.contains("enabled:")), lines.toString());
        assertEquals(1, lines.stream().filter(line -> line.startsWith("# The server list while")).count());
    }
}
