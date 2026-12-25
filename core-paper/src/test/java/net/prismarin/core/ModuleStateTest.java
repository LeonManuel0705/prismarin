// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.core.compat.CompatibilityMode;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.junit.jupiter.api.Test;

class ModuleStateTest {

    private static CoreConfig config(Map<String, Boolean> modules, Map<String, Boolean> systems) {
        return new CoreConfig("lobby", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, modules, systems, true,
                SqlSettings.DEFAULT);
    }

    private static ModuleState state(Map<String, Boolean> modules, Map<String, Boolean> systems, boolean detect,
                                     Predicate<String> installed) {
        return ModuleState.compute(config(modules, systems),
                detect ? CompatibilitySettings.DEFAULT : CompatibilitySettings.allKeep(), installed);
    }

    @Test
    void everythingIsOnByDefault() {
        ModuleState state = state(Map.of(), Map.of(), true, name -> false);
        assertEquals(CoreModules.ALL, state.enabledModules());
    }

    @Test
    void conflictingPluginSwitchesModuleOff() {
        ModuleState state = state(Map.of(), Map.of(), true, Set.of("TAB", "LPC")::contains);
        assertFalse(state.enabled(CoreModules.TABLIST));
        assertFalse(state.enabled(CoreModules.CHAT));
        assertTrue(state.enabled(CoreModules.SIDEBAR));
        assertTrue(state.disabledReasons().get(CoreModules.TABLIST).startsWith("TAB is installed"));
    }

    @Test
    void autoDetectCanBeTurnedOff() {
        ModuleState state = state(Map.of(), Map.of(), false, Set.of("TAB")::contains);
        assertTrue(state.enabled(CoreModules.TABLIST));
    }

    @Test
    void disabledSystemTakesDependentModulesWithIt() {
        ModuleState state = state(Map.of(), Map.of("economy", false), true, name -> false);
        assertFalse(state.enabled(CoreModules.ECONOMY_COMMANDS));
        assertFalse(state.enabled(CoreModules.VAULT));
        assertEquals("the economy system is disabled", state.disabledReasons().get(CoreModules.VAULT));
        assertTrue(state.enabled(CoreModules.NETWORK_MENU));
    }

    @Test
    void staffModeIsAModuleThatCanBeSwitchedOff() {
        ModuleState state = state(Map.of("staff-mode", false), Map.of(), true, name -> false);

        assertTrue(CoreModules.ALL.contains(CoreModules.STAFF_MODE));
        assertFalse(state.enabled(CoreModules.STAFF_MODE));
        assertEquals("it is switched off in config.yml", state.disabledReasons().get(CoreModules.STAFF_MODE));
    }

    @Test
    void configSwitchWins() {
        ModuleState state = state(Map.of("vault", false), Map.of(), true, name -> false);
        assertEquals("it is switched off in config.yml", state.disabledReasons().get(CoreModules.VAULT));
    }

    @Test
    void rewardPluginsTakeOverTheRewardModules() {
        ModuleState state = state(Map.of(), Map.of(), true,
                Set.of("VotingPlugin", "DailyRewards")::contains);

        assertFalse(state.enabled(CoreModules.VOTE_REWARDS));
        assertFalse(state.enabled(CoreModules.DAILY_REWARDS));
        assertTrue(state.enabled(CoreModules.STATS));
    }

    @Test
    void playtimeGoesOffWithTheStatsModule() {
        ModuleState state = state(Map.of("stats", false), Map.of(), true, name -> false);
        ModuleState both = state(Map.of("stats", false, "playtime", false), Map.of(), true,
                name -> false);

        assertFalse(state.enabled(CoreModules.PLAYTIME));
        assertEquals("it needs the stats module, which is off", state.disabledReasons().get(CoreModules.PLAYTIME));
        assertEquals("it is switched off in config.yml", both.disabledReasons().get(CoreModules.PLAYTIME));
        assertTrue(state(Map.of(), Map.of(), true, name -> false)
                .enabled(CoreModules.PLAYTIME));
    }

    @Test
    void otherCosmeticPluginsTakeOverTheCosmetics() {
        ModuleState state = state(Map.of(), Map.of(), true, Set.of("UltraCosmetics")::contains);
        ModuleState own = state(Map.of(), Map.of(), true, name -> false);

        assertFalse(state.enabled(CoreModules.COSMETICS));
        assertTrue(own.enabled(CoreModules.COSMETICS));
        assertTrue(state.disabledReasons().get(CoreModules.COSMETICS).startsWith("UltraCosmetics is installed"));
    }

    @Test
    void otherHomePluginsTakeOverTheHomes() {
        for (String plugin : List.of("Essentials", "CMI", "HuskHomes")) {
            ModuleState state = state(Map.of(), Map.of(), true, plugin::equals);

            assertFalse(state.enabled(CoreModules.HOMES), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.HOMES).startsWith(plugin + " is installed"), plugin);
        }
        assertTrue(CoreModules.ALL.contains(CoreModules.HOMES));
        assertTrue(CoreModules.ALL.containsAll(CoreModules.TRAVEL));
        assertTrue(state(Map.of(), Map.of(), true, name -> false).travelEnabled());
        assertFalse(state(travelOff(), Map.of(), true, name -> false).travelEnabled());
        assertTrue(state(Map.of(), Map.of(), false, "HuskHomes"::equals)
                .enabled(CoreModules.HOMES));
        assertFalse(state(Map.of("homes", false), Map.of(), true, name -> false)
                .enabled(CoreModules.HOMES));
    }

    @Test
    void otherHomePluginsTakeOverTheWarps() {
        for (String plugin : List.of("Essentials", "CMI", "HuskHomes")) {
            ModuleState state = state(Map.of(), Map.of(), true, plugin::equals);

            assertFalse(state.enabled(CoreModules.WARPS), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.WARPS).startsWith(plugin + " is installed"), plugin);
        }
        assertTrue(CoreModules.ALL.contains(CoreModules.WARPS));
        assertTrue(CoreModules.TRAVEL.contains(CoreModules.WARPS));
        assertTrue(state(Map.of("homes", false), Map.of(), true, name -> false)
                .travelEnabled());
        assertFalse(state(Map.of("warps", false), Map.of(), true, name -> false)
                .enabled(CoreModules.WARPS));
    }

    @Test
    void otherSpawnPluginsTakeOverTheSpawn() {
        for (String plugin : List.of("EssentialsSpawn", "CMI", "HuskHomes")) {
            ModuleState state = state(Map.of(), Map.of(), true, plugin::equals);

            assertFalse(state.enabled(CoreModules.SPAWN), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.SPAWN).startsWith(plugin + " is installed"), plugin);
        }
        ModuleState essentials = state(Map.of(), Map.of(), true, "Essentials"::equals);
        assertTrue(essentials.enabled(CoreModules.SPAWN));
        assertFalse(essentials.enabled(CoreModules.HOMES));
        assertTrue(CoreModules.ALL.contains(CoreModules.SPAWN));
        assertTrue(CoreModules.TRAVEL.contains(CoreModules.SPAWN));
        assertTrue(state(Map.of("homes", false), Map.of(), true, name -> false)
                .travelEnabled());
        assertTrue(state(Map.of(), Map.of(), false, "EssentialsSpawn"::equals)
                .enabled(CoreModules.SPAWN));
        assertFalse(state(Map.of("spawn", false), Map.of(), true, name -> false)
                .enabled(CoreModules.SPAWN));
    }

    @Test
    void eachModuleCanBeKeptOrSwitchedOffOnItsOwn() {
        CompatibilitySettings settings = new CompatibilitySettings(Map.of(CoreModules.HOMES, CompatibilityMode.KEEP,
                CoreModules.VANISH, CompatibilityMode.OFF), false, List.of());
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of()), settings, "Essentials"::equals);

        assertTrue(state.enabled(CoreModules.HOMES));
        assertEquals(Map.of(CoreModules.HOMES, "Essentials"), state.kept());
        assertFalse(state.enabled(CoreModules.VANISH));
        assertEquals("compatibility.vanish is off", state.disabledReasons().get(CoreModules.VANISH));
        assertFalse(state.enabled(CoreModules.WARPS));
        assertEquals("Essentials", state.leftTo().get(CoreModules.WARPS));
        assertEquals("Essentials is installed (set compatibility.warps to keep to keep it)",
                state.disabledReasons().get(CoreModules.WARPS));
        assertFalse(state.leftTo().containsKey(CoreModules.VANISH));
        assertFalse(ModuleState.compute(config(Map.of(), Map.of()), settings, name -> false)
                .enabled(CoreModules.VANISH));
    }

    @Test
    void theOldAutoDetectSwitchKeepsEveryModule() {
        ModuleState state = state(Map.of(), Map.of(), false, Set.of("Essentials", "SuperVanish", "TAB")::contains);

        assertEquals(CoreModules.ALL, state.enabledModules());
        assertTrue(state.leftTo().isEmpty());
        assertEquals("SuperVanish", state.kept().get(CoreModules.VANISH));
        assertEquals("TAB", state.kept().get(CoreModules.TABLIST));
    }

    @Test
    void essentialsTakesOverEveryFeatureItForwardsToOthers() {
        ModuleState state = state(Map.of(), Map.of(), true, "Essentials"::equals);

        for (String module : List.of(CoreModules.VANISH, CoreModules.NICK, CoreModules.PLAYTIME,
                CoreModules.ECONOMY_COMMANDS, CoreModules.ESSENTIALS, CoreModules.HOMES, CoreModules.WARPS)) {
            assertFalse(state.enabled(module), module);
            assertEquals("Essentials", state.leftTo().get(module), module);
        }
        assertTrue(state.enabled(CoreModules.SPAWN));
        assertTrue(state.enabled(CoreModules.JOIN_MESSAGES));
        assertTrue(state.enabled(CoreModules.VAULT));
    }

    @Test
    void knownRivalsTakeOverTheirModule() {
        Map<String, List<String>> rivals = Map.of(
                CoreModules.VANISH, List.of("SuperVanish", "PremiumVanish", "CMI"),
                CoreModules.NICK, List.of("CMI", "EazyNick"),
                CoreModules.PLAYTIME, List.of("CMI"),
                CoreModules.ECONOMY_COMMANDS, List.of("CMI"),
                CoreModules.JOIN_MESSAGES, List.of("CMI", "CustomJoinMessages", "RocketJoin"),
                CoreModules.TABLIST, List.of("TAB", "TAB-Bridge"),
                CoreModules.ESSENTIALS, List.of("zEssentials"),
                CoreModules.HOMES, List.of("zEssentials", "AdvancedTeleport"),
                CoreModules.WARPS, List.of("zEssentials", "AdvancedTeleport"),
                CoreModules.SPAWN, List.of("zEssentials", "AdvancedTeleport"));
        rivals.forEach((module, plugins) -> plugins.forEach(plugin -> {
            ModuleState state = state(Map.of(), Map.of(), true, plugin::equals);
            assertFalse(state.enabled(module), module + " with " + plugin);
            assertEquals(plugin, state.leftTo().get(module), module + " with " + plugin);
        }));
        assertTrue(state(Map.of(), Map.of(), true, "AdvancedTeleport"::equals).enabled(CoreModules.ESSENTIALS));
        assertTrue(state(Map.of(), Map.of(), true, "SuperVanish"::equals).enabled(CoreModules.NICK));
    }

    private static Map<String, Boolean> travelOff() {
        Map<String, Boolean> modules = new HashMap<>();
        CoreModules.TRAVEL.forEach(module -> modules.put(module, false));
        return modules;
    }
}
