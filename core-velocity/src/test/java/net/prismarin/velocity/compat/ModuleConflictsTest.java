// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.velocity.PrismarinVelocityPlugin;
import net.prismarin.velocity.ProxyModules;
import org.junit.jupiter.api.Test;

class ModuleConflictsTest {

    private static CoreConfig config(Map<String, Boolean> modules) {
        return new CoreConfig("proxy", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en", Branding.DEFAULT,
                List.of(Currency.COINS), Currency.COINS, modules, Map.of(), true, SqlSettings.DEFAULT);
    }

    private static CompatibilitySettings settings(Map<String, CompatibilityMode> modes, boolean autoDetect) {
        return new CompatibilitySettings(modes, autoDetect, List.of());
    }

    @Test
    void nothingStepsBackWithoutACompetitor() {
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), CompatibilitySettings.DEFAULT,
                id -> false);

        assertEquals(Map.of(), conflicts.steppedBack());
        assertEquals(List.of(), conflicts.off());
        CoreConfig config = config(Map.of());
        assertSame(config, conflicts.apply(config));
    }

    @Test
    void autoStepsTheWholeModuleBackWhileACompetitorIsLoaded() {
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), CompatibilitySettings.DEFAULT,
                Set.of("litebans", "minimotd-velocity")::contains);

        assertEquals(Map.of(ProxyModules.PUNISHMENTS, "LiteBans", ProxyModules.ALTS, "LiteBans",
                ProxyModules.MOTD, "MiniMOTD"), conflicts.steppedBack());
        assertFalse(conflicts.active(ProxyModules.PUNISHMENTS));
        assertTrue(conflicts.active(ProxyModules.REPORTS));

        CoreConfig applied = conflicts.apply(config(Map.of()));
        assertFalse(applied.moduleEnabled(ProxyModules.PUNISHMENTS));
        assertFalse(applied.moduleEnabled(ProxyModules.MOTD));
        assertTrue(applied.moduleEnabled(ProxyModules.REPORTS));
    }

    @Test
    void kennytvMaintenanceTakesBothMaintenanceModules() {
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), CompatibilitySettings.DEFAULT,
                "maintenance"::equals);

        assertEquals(Set.of(ProxyModules.MAINTENANCE, ProxyModules.SERVER_MAINTENANCE),
                conflicts.steppedBack().keySet());
    }

    @Test
    void keepNeverStepsBackAndOffAlwaysSwitchesTheModuleOff() {
        CompatibilitySettings settings = settings(Map.of(ProxyModules.PUNISHMENTS, CompatibilityMode.KEEP,
                ProxyModules.QUEUE, CompatibilityMode.OFF), true);

        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), settings, "libertybans"::equals);

        assertEquals(Map.of(ProxyModules.PUNISHMENTS, "LibertyBans"), conflicts.kept());
        assertEquals(Map.of(ProxyModules.ALTS, "LibertyBans"), conflicts.steppedBack());
        assertEquals(List.of(ProxyModules.QUEUE), conflicts.off());
        assertTrue(conflicts.active(ProxyModules.PUNISHMENTS));
        assertFalse(conflicts.apply(config(Map.of())).moduleEnabled(ProxyModules.QUEUE));
    }

    @Test
    void autoDetectFalseKeepsAutoModulesUnderItsOwnReason() {
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of()), settings(Map.of(ProxyModules.VOTES,
                CompatibilityMode.KEEP), false), Set.of("huskchat", "votingplugin")::contains);

        assertEquals(Map.of(), conflicts.steppedBack());
        assertEquals(Map.of(ProxyModules.PRIVATE_MESSAGES, "HuskChat"), conflicts.undetected());
        assertEquals(Map.of(ProxyModules.VOTES, "VotingPlugin"), conflicts.kept());
        assertTrue(conflicts.active(ProxyModules.PRIVATE_MESSAGES));
    }

    @Test
    void keepOnAModuleThatOnlyYieldsCommandsIsListedOnItsOwn() {
        CompatibilitySettings settings = settings(Map.of(ProxyModules.PRIVATE_MESSAGES, CompatibilityMode.KEEP,
                ProxyModules.CLANS, CompatibilityMode.KEEP, ProxyModules.VOTES, CompatibilityMode.KEEP,
                ProxyModules.MOTD, CompatibilityMode.KEEP, ProxyModules.PARTY, CompatibilityMode.OFF), true);

        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of(ProxyModules.CLANS, false)), settings,
                "votingplugin"::equals);

        assertEquals(List.of(ProxyModules.PRIVATE_MESSAGES), conflicts.keptCommands());
        assertEquals(Map.of(ProxyModules.VOTES, "VotingPlugin"), conflicts.kept());
        assertEquals(List.of(ProxyModules.PARTY), conflicts.off());
        assertEquals(List.of(), ModuleConflicts.NONE.keptCommands());
    }

    @Test
    void aModuleSwitchedOffInConfigIsLeftAlone() {
        ModuleConflicts conflicts = ModuleConflicts.decide(config(Map.of(ProxyModules.VOTES, false,
                ProxyModules.QUEUE, false)), settings(Map.of(ProxyModules.QUEUE, CompatibilityMode.OFF), true),
                "votingplugin"::equals);

        assertEquals(Map.of(), conflicts.steppedBack());
        assertEquals(List.of(), conflicts.off());
    }

    @Test
    void everyCompetitorIsAnOptionalDependencySoItLoadsFirst() {
        Plugin plugin = PrismarinVelocityPlugin.class.getAnnotation(Plugin.class);
        Map<String, Boolean> dependencies = Arrays.stream(plugin.dependencies())
                .collect(Collectors.toMap(Dependency::id, Dependency::optional));

        for (String id : Competitors.ids()) {
            assertEquals(Boolean.TRUE, dependencies.get(id), id);
        }
    }

    @Test
    void competitorsOnlyNameRealProxyModules() {
        assertTrue(ProxyModules.ALL.containsAll(Competitors.modules()));
        assertEquals(List.of(Competitors.PARTY_AND_FRIENDS), Competitors.of(ProxyModules.FRIENDS));
        assertEquals(List.of(), Competitors.of(ProxyModules.REPORTS));
    }
}
