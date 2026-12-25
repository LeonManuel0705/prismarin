// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompatibilitySettingsTest {

    private static final Predicate<String> NOTHING = name -> false;

    @TempDir
    Path directory;

    @Test
    void everyModuleWithARivalGetsItsOwnSwitch() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("server-id: lobby"));

        CompatibilitySettings settings = CompatibilitySettings.load(file, NOTHING);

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
        assertFalse(settings.upgrade().found());
    }

    @Test
    void theOldSwitchBecomesKeepForEveryModule() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: false"));

        CompatibilitySettings settings = CompatibilitySettings.load(file, NOTHING);
        CompatibilitySettings again = CompatibilitySettings.load(file, NOTHING);

        assertTrue(settings.legacyKeep());
        assertFalse(again.legacyKeep());
        assertTrue(settings.upgrade().everyModule());
        assertTrue(settings.upgrade().warns());
        assertFalse(again.upgrade().found());
        List<String> lines = Files.readAllLines(file);
        assertFalse(lines.stream().anyMatch(line -> line.contains("auto-detect")));
        for (String module : CompatibilitySettings.MODULES) {
            assertTrue(lines.contains("  " + module + ": keep"), module);
            assertEquals(CompatibilityMode.KEEP, settings.mode(module), module);
            assertEquals(CompatibilityMode.KEEP, again.mode(module), module);
        }
    }

    @Test
    void theOldSwitchSetToTrueIsDroppedQuietlyWhenNothingWouldChange() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true", "  homes: keep"));

        CompatibilitySettings settings = CompatibilitySettings.load(file, NOTHING);

        assertFalse(settings.legacyKeep());
        assertEquals(CompatibilityMode.KEEP, settings.mode(CoreModules.HOMES));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.WARPS));
        assertFalse(Files.readString(file).contains("auto-detect"));
        assertTrue(settings.upgrade().found());
        assertFalse(settings.upgrade().warns());
    }

    @Test
    void aServerFromOneDotOneWithEssentialsKeepsWhatItHad() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true"));
        Predicate<String> installed = Set.of("Essentials", "Vault")::contains;

        CompatibilitySettings settings = CompatibilitySettings.load(file, installed);

        assertEquals(Map.of(CoreModules.ECONOMY_COMMANDS, "Essentials", CoreModules.VANISH, "Essentials",
                CoreModules.NICK, "Essentials", CoreModules.VAULT, "Vault"), settings.upgrade().kept());
        List<String> lines = Files.readAllLines(file);
        assertFalse(lines.stream().anyMatch(line -> line.contains("auto-detect")));
        for (String module : List.of(CoreModules.ECONOMY_COMMANDS, CoreModules.VANISH, CoreModules.NICK,
                CoreModules.VAULT)) {
            assertTrue(lines.contains("  " + module + ": keep"), module);
        }
        for (String module : List.of(CoreModules.ESSENTIALS, CoreModules.PLAYTIME, CoreModules.HOMES,
                CoreModules.WARPS, CoreModules.SPAWN, CoreModules.CHAT, CoreModules.JOIN_MESSAGES)) {
            assertTrue(lines.contains("  " + module + ": auto"), module);
        }
        ModuleState modules = ModuleState.compute(config(), settings, installed);
        for (String module : List.of(CoreModules.ECONOMY_COMMANDS, CoreModules.VANISH, CoreModules.NICK,
                CoreModules.VAULT, CoreModules.SPAWN)) {
            assertTrue(modules.enabled(module), module);
        }
        for (String module : List.of(CoreModules.ESSENTIALS, CoreModules.PLAYTIME, CoreModules.HOMES,
                CoreModules.WARPS)) {
            assertFalse(modules.enabled(module), module);
        }
        assertFalse(CompatibilitySettings.load(file, installed).upgrade().found());
    }

    @Test
    void whereOneDotOneSteppedBackTooTheModuleStaysAuto() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true", "  vanish: auto"));

        CompatibilitySettings settings = CompatibilitySettings.load(file,
                Set.of("Essentials", "EazyNick", "TAB", "CustomJoinMessages")::contains);

        assertEquals(Map.of(CoreModules.ECONOMY_COMMANDS, "Essentials",
                CoreModules.JOIN_MESSAGES, "CustomJoinMessages"), settings.upgrade().kept());
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.NICK));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.TABLIST));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.ESSENTIALS));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.VANISH));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.VAULT));
    }

    @Test
    void newRivalsOfOldModulesAreKept() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true"));

        CompatibilitySettings settings = CompatibilitySettings.load(file,
                Set.of("TAB-Bridge", "zEssentials", "SuperVanish")::contains);

        assertEquals(Map.of(CoreModules.TABLIST, "TAB-Bridge", CoreModules.ESSENTIALS, "zEssentials",
                CoreModules.VANISH, "SuperVanish"), settings.upgrade().kept());
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.HOMES));
        assertEquals(CompatibilityMode.KEEP, settings.mode(CoreModules.TABLIST));
    }

    @Test
    void theUpgradeNoticeNamesEveryKeptModuleAndTheWayBack() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: true"));

        CompatibilityUpgrade upgrade = CompatibilitySettings.load(file,
                Set.of("Essentials", "Vault")::contains).upgrade();

        assertTrue(upgrade.warns());
        List<String> notice = upgrade.notice();
        assertTrue(notice.stream().anyMatch(line -> line.contains("economy-commands") && line.contains("Essentials")));
        assertTrue(notice.stream().anyMatch(line -> line.contains("vault") && line.contains("Vault economy")));
        assertTrue(notice.stream().anyMatch(line -> line.contains("compatibility.<module>")
                && line.contains("auto")));
        assertTrue(notice.stream().anyMatch(line -> line.contains("1.2 rules") && line.contains("registered it first")
                && line.contains("/prismarin compat")));
        assertFalse(String.join("\n", notice).contains("\u2014"));
    }

    @Test
    void theNoticeForEveryModuleKeptPromisesTheModulesAndNotTheOldNames() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  auto-detect: false"));

        List<String> notice = CompatibilitySettings.load(file, NOTHING).upgrade().notice();

        assertTrue(notice.getFirst().contains("every module was set to keep and stays on as in 1.1"));
        assertFalse(String.join(" ", notice).contains("as before"));
        assertTrue(notice.stream().anyMatch(line -> line.contains("1.2 rules")));
    }

    @Test
    void writtenModesAreReadAndUnknownOnesWarn() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of("compatibility:", "  vanish: off", "  nick: 'off'", "  homes: Keep",
                "  tablist: maybe"));

        CompatibilitySettings settings = CompatibilitySettings.load(file, NOTHING);

        assertEquals(CompatibilityMode.OFF, settings.mode(CoreModules.VANISH));
        assertEquals(CompatibilityMode.OFF, settings.mode(CoreModules.NICK));
        assertEquals(CompatibilityMode.KEEP, settings.mode(CoreModules.HOMES));
        assertEquals(CompatibilityMode.AUTO, settings.mode(CoreModules.TABLIST));
        assertEquals(List.of("compatibility.tablist: 'maybe' is no mode, use auto, keep or off. Using auto."),
                settings.warnings());
        List<String> lines = Files.readAllLines(file);
        assertTrue(lines.contains("  tablist: maybe"));
        assertFalse(lines.contains("  vanish: false"));
        assertEquals(CompatibilityMode.OFF, CompatibilitySettings.load(file, NOTHING).mode(CoreModules.VANISH));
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

    private static CoreConfig config() {
        return new CoreConfig("lobby", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
    }
}
