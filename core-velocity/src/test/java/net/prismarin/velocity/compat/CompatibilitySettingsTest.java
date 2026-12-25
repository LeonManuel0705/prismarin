// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.velocity.ProxyModules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompatibilitySettingsTest {

    private static final Predicate<String> NOTHING = id -> false;
    private static final Predicate<String> EVERY_MODULE = module -> true;
    private static final Predicate<String> LIBERTYBANS = "libertybans"::equals;
    private static final String CONFIG_1_1 = """
            server-id: proxy
            modules:
              punishments: true
              votes: false
            compatibility:
              auto-detect: true
            """;

    @TempDir
    Path directory;

    @Test
    void aFreshConfigGetsAutoForEveryModuleThatCanStepBack() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, "modules:\n  motd: true\n");

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE);

        String written = Files.readString(file);
        assertTrue(written.contains("motd: true"));
        assertTrue(CompatibilitySettings.MODULES.containsAll(Competitors.modules()));
        assertTrue(CompatibilitySettings.MODULES.containsAll(ProxyCommands.YIELDING_MODULES));
        for (String module : CompatibilitySettings.MODULES) {
            assertTrue(written.contains("  " + module + ": auto"), module);
            assertEquals(CompatibilityMode.AUTO, settings.mode(module));
        }
        assertFalse(written.contains("auto-detect"));
        assertTrue(settings.autoDetect());
        assertEquals(List.of(), settings.warnings());
        assertSame(CompatibilityUpgrade.NONE, settings.upgrade());
    }

    @Test
    void aConfigFrom11KeepsWhatWouldNowStepBackOrYield() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, CONFIG_1_1);

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                module -> !module.equals(ProxyModules.VOTES));

        Map<String, String> kept = new LinkedHashMap<>();
        kept.put(ProxyModules.PUNISHMENTS, "LibertyBans is installed");
        kept.put(ProxyModules.ALTS, "LibertyBans is installed");
        kept.put(ProxyModules.FRIENDS, CompatibilityUpgrade.YIELDS);
        kept.put(ProxyModules.PARTY, CompatibilityUpgrade.YIELDS);
        kept.put(ProxyModules.PRIVATE_MESSAGES, CompatibilityUpgrade.YIELDS);
        kept.put(ProxyModules.CLANS, CompatibilityUpgrade.YIELDS);
        assertTrue(settings.upgrade().found());
        assertEquals(List.copyOf(kept.entrySet()), List.copyOf(settings.upgrade().kept().entrySet()));
        for (String module : CompatibilitySettings.MODULES) {
            assertEquals(kept.containsKey(module) ? CompatibilityMode.KEEP : CompatibilityMode.AUTO,
                    settings.mode(module), module);
        }
        assertTrue(settings.autoDetect());
        List<String> lines = Files.readAllLines(file);
        assertTrue(lines.containsAll(List.of("  auto-detect: true", "  punishments: keep", "  alts: keep",
                "  private-messages: keep", "  clans: keep", "  motd: auto", "  queue: auto", "  votes: auto")));

        CoreConfig config = config(Map.of());
        ModuleConflicts conflicts = ModuleConflicts.decide(config, settings, LIBERTYBANS);
        assertEquals(Map.of(), conflicts.steppedBack());
        assertEquals(Map.of(ProxyModules.PUNISHMENTS, "LibertyBans", ProxyModules.ALTS, "LibertyBans"),
                conflicts.kept());
        assertEquals(List.of(ProxyModules.FRIENDS, ProxyModules.PARTY, ProxyModules.PRIVATE_MESSAGES,
                ProxyModules.CLANS), conflicts.keptCommands());
    }

    @Test
    void theUpgradeNoticeNamesEveryKeptModuleAndTheWayBack() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, CONFIG_1_1);

        CompatibilityUpgrade upgrade = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE).upgrade();

        assertTrue(upgrade.warns());
        List<String> notice = upgrade.notice();
        assertTrue(notice.getFirst().contains("1.1"));
        assertTrue(notice.contains("  compatibility.punishments: keep (LibertyBans is installed)"));
        assertTrue(notice.contains("  compatibility.private-messages: keep (" + CompatibilityUpgrade.YIELDS + ")"));
        assertTrue(notice.contains("  compatibility.votes: keep (" + CompatibilityUpgrade.YIELDS + ")"));
        assertTrue(notice.getLast().contains("compatibility.<module> to auto"));
        assertTrue(notice.getLast().contains("/prismarinproxy compat"));
        assertEquals(2 + upgrade.kept().size(), notice.size());
        for (String line : notice) {
            assertFalse(line.contains("\u2014") || line.contains("\u2013") || line.contains(" - "), line);
        }
    }

    @Test
    void anUpgradedConfigIsNotDetectedAgain() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, CONFIG_1_1);
        CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS, EVERY_MODULE);
        Files.writeString(file, Files.readString(file).replace("private-messages: keep", "private-messages: auto"));
        String upgraded = Files.readString(file);

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE);

        assertSame(CompatibilityUpgrade.NONE, settings.upgrade());
        assertFalse(settings.upgrade().warns());
        assertEquals(upgraded, Files.readString(file));
        assertEquals(CompatibilityMode.KEEP, settings.mode(ProxyModules.PUNISHMENTS));
        assertEquals(CompatibilityMode.KEEP, settings.mode(ProxyModules.FRIENDS));
        assertEquals(CompatibilityMode.AUTO, settings.mode(ProxyModules.PRIVATE_MESSAGES));
    }

    @Test
    void autoDetectFalseFrom11StaysTheSwitchAndNeedsNoKeep() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, CONFIG_1_1.replace("auto-detect: true", "auto-detect: false"));

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE);

        assertTrue(settings.upgrade().found());
        assertFalse(settings.upgrade().warns());
        assertEquals(List.of(), settings.upgrade().notice());
        assertFalse(settings.autoDetect());
        for (String module : CompatibilitySettings.MODULES) {
            assertEquals(CompatibilityMode.AUTO, settings.mode(module), module);
        }
        assertTrue(Files.readAllLines(file).contains("  auto-detect: false"));
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), settings, LIBERTYBANS);
        assertEquals(Map.of(), conflicts.steppedBack());
        assertEquals(Set.of(ProxyModules.PUNISHMENTS, ProxyModules.ALTS), conflicts.undetected().keySet());
        assertSame(CompatibilityUpgrade.NONE, CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE).upgrade());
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

        CompatibilitySettings settings = CompatibilitySettings.load(file, ProxyModules.ALL, LIBERTYBANS,
                EVERY_MODULE);

        assertSame(CompatibilityUpgrade.NONE, settings.upgrade());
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
        assertTrue(written.contains("alts: auto"));
        assertEquals(CompatibilityMode.OFF, CompatibilitySettings.load(file, ProxyModules.ALL, NOTHING, EVERY_MODULE)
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

    private static CoreConfig config(Map<String, Boolean> modules) {
        return new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en", Branding.DEFAULT,
                List.of(Currency.COINS), Currency.COINS, modules, Map.of(), true, SqlSettings.DEFAULT);
    }
}
