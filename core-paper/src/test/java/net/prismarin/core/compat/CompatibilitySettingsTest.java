package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.prismarin.core.CoreModules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompatibilitySettingsTest {

    @TempDir
    Path directory;

    @Test
    void everyModuleWithARivalGetsItsOwnSwitch() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("server-id: lobby"));

        CompatibilitySettings settings = CompatibilitySettings.load(file);

        List<String> lines = Files.readAllLines(file);
        assertTrue(lines.contains("server-id: lobby"));
        assertTrue(lines.contains("compatibility:"));
        for (String module : CompatibilitySettings.MODULES) {
            assertTrue(lines.contains("  " + module + ": auto"), module);
            assertEquals(CompatibilityMode.AUTO, settings.mode(module), module);
        }
        assertFalse(CompatibilitySettings.MODULES.contains(CoreModules.QUEUE));
        assertFalse(settings.legacyKeep());
        assertTrue(settings.warnings().isEmpty());
    }

    @Test
    void theOldSwitchBecomesKeepForEveryModule() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: false"));

        CompatibilitySettings settings = CompatibilitySettings.load(file);
        CompatibilitySettings again = CompatibilitySettings.load(file);

        assertTrue(settings.legacyKeep());
        assertFalse(again.legacyKeep());
        List<String> lines = Files.readAllLines(file);
        assertFalse(lines.stream().anyMatch(line -> line.contains("auto-detect")));
        for (String module : CompatibilitySettings.MODULES) {
            assertTrue(lines.contains("  " + module + ": keep"), module);
            assertEquals(CompatibilityMode.KEEP, settings.mode(module), module);
            assertEquals(CompatibilityMode.KEEP, again.mode(module), module);
        }
    }

    @Test
    void theOldSwitchSetToTrueIsDroppedQuietly() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true", "  homes: keep"));

        CompatibilitySettings settings = CompatibilitySettings.load(file);

        assertFalse(settings.legacyKeep());
        assertEquals(CompatibilityMode.KEEP, settings.mode(CoreModules.HOMES));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.WARPS));
        assertFalse(Files.readString(file).contains("auto-detect"));
    }

    @Test
    void writtenModesAreReadAndUnknownOnesWarn() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  vanish: off", "  nick: 'off'", "  homes: Keep",
                "  tablist: maybe"));

        CompatibilitySettings settings = CompatibilitySettings.load(file);

        assertEquals(CompatibilityMode.OFF, settings.mode(CoreModules.VANISH));
        assertEquals(CompatibilityMode.OFF, settings.mode(CoreModules.NICK));
        assertEquals(CompatibilityMode.KEEP, settings.mode(CoreModules.HOMES));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.TABLIST));
        assertEquals(List.of("compatibility.tablist: 'maybe' is no mode, use auto, keep or off. Using auto."),
                settings.warnings());
        List<String> lines = Files.readAllLines(file);
        assertTrue(lines.contains("  tablist: maybe"));
        assertFalse(lines.contains("  vanish: false"));
        assertEquals(CompatibilityMode.OFF, CompatibilitySettings.load(file).mode(CoreModules.VANISH));
    }

    @Test
    void yamlBooleansCountAsAutoOrOff() {
        assertEquals(Optional.of(CompatibilityMode.AUTO), CompatibilitySettings.parse(true));
        assertEquals(Optional.of(CompatibilityMode.OFF), CompatibilitySettings.parse(false));
        assertEquals(Optional.of(CompatibilityMode.KEEP), CompatibilitySettings.parse(" keep "));
        assertEquals(Optional.empty(), CompatibilitySettings.parse(null));
        assertEquals(Optional.empty(), CompatibilitySettings.parse("yes please"));
    }

    @Test
    void withoutAConfigEveryModuleStepsBack() {
        assertEquals(CompatibilityMode.AUTO, CompatibilitySettings.DEFAULT.mode(CoreModules.VANISH));
        assertEquals(CompatibilityMode.KEEP, CompatibilitySettings.allKeep().mode(CoreModules.VANISH));
    }
}
