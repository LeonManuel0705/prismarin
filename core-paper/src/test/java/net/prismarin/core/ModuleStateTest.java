package net.prismarin.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.junit.jupiter.api.Test;

class ModuleStateTest {

    private static CoreConfig config(Map<String, Boolean> modules, Map<String, Boolean> systems, boolean detect) {
        return new CoreConfig("lobby", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, modules, systems, detect,
                SqlSettings.DEFAULT);
    }

    @Test
    void everythingIsOnByDefault() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), name -> false);
        assertEquals(CoreModules.ALL, state.enabledModules());
    }

    @Test
    void conflictingPluginSwitchesModuleOff() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), Set.of("TAB", "LPC")::contains);
        assertFalse(state.enabled(CoreModules.TABLIST));
        assertFalse(state.enabled(CoreModules.CHAT));
        assertTrue(state.enabled(CoreModules.SIDEBAR));
        assertTrue(state.disabledReasons().get(CoreModules.TABLIST).startsWith("TAB is installed"));
    }

    @Test
    void autoDetectCanBeTurnedOff() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), false), Set.of("TAB")::contains);
        assertTrue(state.enabled(CoreModules.TABLIST));
    }

    @Test
    void disabledSystemTakesDependentModulesWithIt() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of("economy", false), true), name -> false);
        assertFalse(state.enabled(CoreModules.ECONOMY_COMMANDS));
        assertFalse(state.enabled(CoreModules.VAULT));
        assertEquals("the economy system is disabled", state.disabledReasons().get(CoreModules.VAULT));
        assertTrue(state.enabled(CoreModules.NETWORK_MENU));
    }

    @Test
    void staffModeIsAModuleThatCanBeSwitchedOff() {
        ModuleState state = ModuleState.compute(config(Map.of("staff-mode", false), Map.of(), true), name -> false);

        assertTrue(CoreModules.ALL.contains(CoreModules.STAFF_MODE));
        assertFalse(state.enabled(CoreModules.STAFF_MODE));
        assertEquals("it is switched off in config.yml", state.disabledReasons().get(CoreModules.STAFF_MODE));
    }

    @Test
    void configSwitchWins() {
        ModuleState state = ModuleState.compute(config(Map.of("vault", false), Map.of(), true), name -> false);
        assertEquals("it is switched off in config.yml", state.disabledReasons().get(CoreModules.VAULT));
    }

    @Test
    void rewardPluginsTakeOverTheRewardModules() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true),
                Set.of("VotingPlugin", "DailyRewards")::contains);

        assertFalse(state.enabled(CoreModules.VOTE_REWARDS));
        assertFalse(state.enabled(CoreModules.DAILY_REWARDS));
        assertTrue(state.enabled(CoreModules.STATS));
    }

    @Test
    void playtimeGoesOffWithTheStatsModule() {
        ModuleState state = ModuleState.compute(config(Map.of("stats", false), Map.of(), true), name -> false);
        ModuleState both = ModuleState.compute(config(Map.of("stats", false, "playtime", false), Map.of(), true),
                name -> false);

        assertFalse(state.enabled(CoreModules.PLAYTIME));
        assertEquals("it needs the stats module, which is off", state.disabledReasons().get(CoreModules.PLAYTIME));
        assertEquals("it is switched off in config.yml", both.disabledReasons().get(CoreModules.PLAYTIME));
        assertTrue(ModuleState.compute(config(Map.of(), Map.of(), true), name -> false)
                .enabled(CoreModules.PLAYTIME));
    }

    @Test
    void otherCosmeticPluginsTakeOverTheCosmetics() {
        ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), Set.of("UltraCosmetics")::contains);
        ModuleState own = ModuleState.compute(config(Map.of(), Map.of(), true), name -> false);

        assertFalse(state.enabled(CoreModules.COSMETICS));
        assertTrue(own.enabled(CoreModules.COSMETICS));
        assertTrue(state.disabledReasons().get(CoreModules.COSMETICS).startsWith("UltraCosmetics is installed"));
    }

    @Test
    void otherHomePluginsTakeOverTheHomes() {
        for (String plugin : List.of("Essentials", "CMI", "HuskHomes")) {
            ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), plugin::equals);

            assertFalse(state.enabled(CoreModules.HOMES), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.HOMES).startsWith(plugin + " is installed"), plugin);
        }
        assertTrue(CoreModules.ALL.contains(CoreModules.HOMES));
        assertTrue(CoreModules.ALL.containsAll(CoreModules.TRAVEL));
        assertTrue(ModuleState.compute(config(Map.of(), Map.of(), true), name -> false).travelEnabled());
        assertFalse(ModuleState.compute(config(travelOff(), Map.of(), true), name -> false).travelEnabled());
        assertTrue(ModuleState.compute(config(Map.of(), Map.of(), false), "HuskHomes"::equals)
                .enabled(CoreModules.HOMES));
        assertFalse(ModuleState.compute(config(Map.of("homes", false), Map.of(), true), name -> false)
                .enabled(CoreModules.HOMES));
    }

    @Test
    void otherHomePluginsTakeOverTheWarps() {
        for (String plugin : List.of("Essentials", "CMI", "HuskHomes")) {
            ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), plugin::equals);

            assertFalse(state.enabled(CoreModules.WARPS), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.WARPS).startsWith(plugin + " is installed"), plugin);
        }
        assertTrue(CoreModules.ALL.contains(CoreModules.WARPS));
        assertTrue(CoreModules.TRAVEL.contains(CoreModules.WARPS));
        assertTrue(ModuleState.compute(config(Map.of("homes", false), Map.of(), true), name -> false)
                .travelEnabled());
        assertFalse(ModuleState.compute(config(Map.of("warps", false), Map.of(), true), name -> false)
                .enabled(CoreModules.WARPS));
    }

    @Test
    void otherSpawnPluginsTakeOverTheSpawn() {
        for (String plugin : List.of("EssentialsSpawn", "CMI", "HuskHomes")) {
            ModuleState state = ModuleState.compute(config(Map.of(), Map.of(), true), plugin::equals);

            assertFalse(state.enabled(CoreModules.SPAWN), plugin);
            assertTrue(state.disabledReasons().get(CoreModules.SPAWN).startsWith(plugin + " is installed"), plugin);
        }
        ModuleState essentials = ModuleState.compute(config(Map.of(), Map.of(), true), "Essentials"::equals);
        assertTrue(essentials.enabled(CoreModules.SPAWN));
        assertFalse(essentials.enabled(CoreModules.HOMES));
        assertTrue(CoreModules.ALL.contains(CoreModules.SPAWN));
        assertTrue(CoreModules.TRAVEL.contains(CoreModules.SPAWN));
        assertTrue(ModuleState.compute(config(Map.of("homes", false), Map.of(), true), name -> false)
                .travelEnabled());
        assertTrue(ModuleState.compute(config(Map.of(), Map.of(), false), "EssentialsSpawn"::equals)
                .enabled(CoreModules.SPAWN));
        assertFalse(ModuleState.compute(config(Map.of("spawn", false), Map.of(), true), name -> false)
                .enabled(CoreModules.SPAWN));
    }

    private static Map<String, Boolean> travelOff() {
        Map<String, Boolean> modules = new HashMap<>();
        CoreModules.TRAVEL.forEach(module -> modules.put(module, false));
        return modules;
    }
}
