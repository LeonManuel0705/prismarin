// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.velocity.ProxyModules;
import org.junit.jupiter.api.Test;

class ProxyCompatibilityTest {

    @Test
    void aQuietStartSaysSoInOneLine() {
        assertEquals(List.of("Compatibility: no other plugin provides a PRISMARIN proxy feature"),
                ProxyCompatibility.lines(ModuleConflicts.NONE, Map.of()));
    }

    @Test
    void theSummaryGroupsModulesAndCommandsByPlugin() {
        CoreConfig config = new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        CompatibilitySettings settings = new CompatibilitySettings(Map.of(ProxyModules.MOTD, CompatibilityMode.KEEP,
                ProxyModules.QUEUE, CompatibilityMode.OFF), true, List.of());
        ModuleConflicts conflicts = ModuleConflicts.decide(config, settings,
                Set.of("libertybans", "serverlistplus")::contains);
        Map<String, String> skipped = new LinkedHashMap<>();
        skipped.put("sc", "HuskChat");
        skipped.put("staffchat", "HuskChat");
        skipped.put("queue", ProxyCommands.UNKNOWN_OWNER);

        assertEquals(List.of(
                "Compatibility with other plugins:",
                "  Modules left to other plugins: punishments, alts to LibertyBans",
                "  Modules kept by compatibility keep: motd next to ServerListPlus",
                "  Modules switched off by compatibility off: queue",
                "  Commands left to other plugins: /sc, /staffchat to HuskChat; /queue to another plugin",
                "  Set compatibility.<module>: keep in config.yml to keep a module anyway."),
                ProxyCompatibility.lines(conflicts, skipped));
    }

    @Test
    void aPunishmentPluginWithoutACommandIsNamedAfterTheStart() {
        CoreConfig config = new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        ModuleConflicts conflicts = ModuleConflicts.decide(config, new CompatibilitySettings(Map.of(), true, List.of()),
                "libertybans"::equals);

        assertTrue(ProxyCompatibility.silentPunishments(conflicts, name -> false).orElseThrow()
                .startsWith("LibertyBans is installed but registered no command"));
        assertEquals(Optional.empty(), ProxyCompatibility.silentPunishments(conflicts, "ban"::equals));
        assertEquals(Optional.empty(), ProxyCompatibility.silentPunishments(conflicts, "libertybans"::equals));
        assertEquals(Optional.empty(), ProxyCompatibility.silentPunishments(ModuleConflicts.NONE, name -> false));
    }

    @Test
    void theTabListAndChatPluginsOfTheProxyAreKnownByTheirIds() {
        assertEquals(Optional.of("TAB"), Competitors.installed(Competitors.TAB_LISTS, "tab"::equals));
        assertEquals(Optional.of("Velocitab"), Competitors.installed(Competitors.TAB_LISTS, "velocitab"::equals));
        assertEquals(Optional.of("CarbonChat"), Competitors.installed(Competitors.CHAT, "carbonchat"::equals));
        assertEquals(Optional.empty(), Competitors.installed(Competitors.CHAT, "tab"::equals));
    }

    @Test
    void modulesThatKeepTheirCommandsOnEveryServerAreListed() {
        CoreConfig config = new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        CompatibilitySettings settings = new CompatibilitySettings(Map.of(ProxyModules.PUNISHMENTS,
                CompatibilityMode.KEEP, ProxyModules.ALTS, CompatibilityMode.KEEP, ProxyModules.PRIVATE_MESSAGES,
                CompatibilityMode.KEEP, ProxyModules.VOTES, CompatibilityMode.KEEP), true, List.of());
        ModuleConflicts conflicts = ModuleConflicts.decide(config, settings, "libertybans"::equals);

        assertEquals(List.of(
                "Compatibility with other plugins:",
                "  Modules kept by compatibility keep: punishments, alts next to LibertyBans",
                "  Modules that keep their commands on every server by compatibility keep: private-messages, votes"),
                ProxyCompatibility.lines(conflicts, Map.of()));
    }

    @Test
    void commandsTakenBackByKeepAreListedWithTheirOtherOwner() {
        assertEquals(List.of(
                "Compatibility with other plugins:",
                "  Commands taken back by compatibility keep: /ban, /mute from LibertyBans"),
                ProxyCompatibility.lines(ModuleConflicts.NONE, Map.of(),
                        new TreeMap<>(Map.of("ban", "LibertyBans", "mute", "LibertyBans")), Map.of()));
        assertEquals(List.of(
                "Compatibility with other plugins:",
                "  Commands taken back because compatibility.auto-detect is false: /maintenance from Maintenance"),
                ProxyCompatibility.lines(ModuleConflicts.NONE, Map.of(), Map.of(),
                        Map.of("maintenance", "Maintenance")));
    }

    @Test
    void autoDetectOffGetsItsOwnReason() {
        CoreConfig config = new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        CompatibilitySettings settings = new CompatibilitySettings(Map.of(ProxyModules.PUNISHMENTS,
                CompatibilityMode.KEEP), false, List.of());
        ModuleConflicts conflicts = ModuleConflicts.decide(config, settings,
                Set.of("libertybans", "huskchat")::contains);

        assertEquals(List.of(
                "Compatibility with other plugins:",
                "  Modules kept by compatibility keep: punishments next to LibertyBans",
                "  Modules kept because compatibility.auto-detect is false: alts next to LibertyBans;"
                        + " private-messages next to HuskChat"),
                ProxyCompatibility.lines(conflicts, Map.of()));
    }
}
