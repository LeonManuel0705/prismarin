package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.prismarin.velocity.ProxyModules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompatibilitySettingsTest {

    @TempDir
    Path directory;

    @Test
    void aFreshConfigGetsAutoForEveryModuleWithACompetitor() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, "modules:\n  motd: true\n");

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL);

        String written = Files.readString(file);
        assertTrue(written.contains("motd: true"));
        for (String module : Competitors.modules()) {
            assertTrue(written.contains("  " + module + ": auto"), module);
            assertEquals(CompatibilityMode.AUTO, settings.mode(module));
        }
        assertTrue(settings.autoDetect());
        assertEquals(List.of(), settings.warnings());
    }

    @Test
    void theOwnersChoicesSurviveAndBareOffMeansOff() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, """
                compatibility:
                  auto-detect: false
                  punishments: keep
                  queue: off
                  motd: OFF
                  votes: sometimes
                  clans: keep
                """);

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL);

        assertEquals(CompatibilityMode.KEEP, settings.mode(ProxyModules.PUNISHMENTS));
        assertEquals(CompatibilityMode.OFF, settings.mode(ProxyModules.QUEUE));
        assertEquals(CompatibilityMode.OFF, settings.mode(ProxyModules.MOTD));
        assertEquals(CompatibilityMode.AUTO, settings.mode(ProxyModules.VOTES));
        assertEquals(CompatibilityMode.KEEP, settings.mode(ProxyModules.CLANS));
        assertFalse(settings.autoDetect());
        assertEquals(List.of("compatibility.votes: 'sometimes' is not auto, keep or off, using auto"),
                settings.warnings());
        String written = Files.readString(file);
        assertTrue(written.contains("punishments: keep"));
        assertTrue(written.contains("votes: sometimes"));
        assertFalse(written.contains("clans: auto"));
        assertFalse(written.contains("queue: false"));
        assertTrue(written.contains("auto-detect: false"));
        assertEquals(CompatibilityMode.OFF, CompatibilitySettings.load(file, ProxyModules.ALL)
                .mode(ProxyModules.QUEUE));
    }

    @Test
    void modesParseLeniently() {
        assertEquals(Optional.of(CompatibilityMode.KEEP), CompatibilityMode.parse(" Keep "));
        assertEquals(Optional.of(CompatibilityMode.OFF), CompatibilityMode.parse("false"));
        assertEquals(Optional.of(CompatibilityMode.AUTO), CompatibilityMode.parse("true"));
        assertEquals(Optional.empty(), CompatibilityMode.parse("never"));
        assertEquals(Optional.empty(), CompatibilityMode.parse(null));
    }
}
