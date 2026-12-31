// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.prismarin.api.PrismarinSystems;
import net.prismarin.core.compat.CompatibilityMode;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.shared.config.CoreConfig;

public final class ModuleState {

    private static final List<String> HOME_PLUGINS = List.of("Essentials", "CMI", "HuskHomes", "zEssentials",
            "AdvancedTeleport");

    static final Map<String, List<String>> CONFLICTS = Map.ofEntries(
            Map.entry(CoreModules.TABLIST, List.of("TAB", "TAB-Bridge")),
            Map.entry(CoreModules.SIDEBAR, List.of("FeatherBoard", "AnimatedScoreboard", "SimpleScore")),
            Map.entry(CoreModules.CHAT, List.of("EssentialsChat", "ChatControl", "ChatControlRed", "VentureChat",
                    "LPC", "DeluxeChat", "CarbonChat", "ChatManager")),
            Map.entry(CoreModules.JOIN_MESSAGES, List.of("CMI", "CustomJoinMessages", "RocketJoin")),
            Map.entry(CoreModules.ECONOMY_COMMANDS, List.of("Essentials", "CMI")),
            Map.entry(CoreModules.VANISH, List.of("SuperVanish", "PremiumVanish", "Essentials", "CMI",
                    "zEssentials")),
            Map.entry(CoreModules.NICK, List.of("EazyNick", "NickNamer", "BetterNick", "Essentials", "CMI")),
            Map.entry(CoreModules.ESSENTIALS, List.of("Essentials", "CMI", "zEssentials")),
            Map.entry(CoreModules.CHAT_FILTER, List.of("ChatSentry", "ChatControl", "ChatControlRed")),
            Map.entry(CoreModules.DAILY_REWARDS, List.of("DailyRewards", "DailyRewardsPlus")),
            Map.entry(CoreModules.VOTE_REWARDS, List.of("VotingPlugin", "SuperbVote")),
            Map.entry(CoreModules.COSMETICS, List.of("UltraCosmetics", "ProCosmetics", "GadgetsMenu",
                    "HMCCosmetics")),
            Map.entry(CoreModules.PLAYTIME, List.of("Essentials", "CMI", "zEssentials")),
            Map.entry(CoreModules.HOMES, HOME_PLUGINS),
            Map.entry(CoreModules.WARPS, HOME_PLUGINS),
            Map.entry(CoreModules.SPAWN, List.of("EssentialsSpawn", "CMI", "HuskHomes", "zEssentials",
                    "AdvancedTeleport")));

    private static final Map<String, String> REQUIRED_SYSTEMS = Map.of(
            CoreModules.ECONOMY_COMMANDS, PrismarinSystems.ECONOMY,
            CoreModules.VAULT, PrismarinSystems.ECONOMY,
            CoreModules.NETWORK_MENU, PrismarinSystems.NETWORK_STATUS,
            CoreModules.PLAY_COMMAND, PrismarinSystems.NETWORK_STATUS);

    private static final Map<String, String> REQUIRED_MODULES = Map.of(
            CoreModules.PLAYTIME, CoreModules.STATS);

    private final Map<String, String> disabled;
    private final Map<String, String> leftTo;
    private final Map<String, String> kept;
    private final CompatibilitySettings compatibility;

    private ModuleState(Map<String, String> disabled, Map<String, String> leftTo, Map<String, String> kept,
                        CompatibilitySettings compatibility) {
        this.disabled = Map.copyOf(disabled);
        this.leftTo = Map.copyOf(leftTo);
        this.kept = Map.copyOf(kept);
        this.compatibility = compatibility;
    }

    public static ModuleState compute(CoreConfig config, CompatibilitySettings compatibility,
                                      Predicate<String> pluginInstalled) {
        Map<String, String> disabled = new LinkedHashMap<>();
        Map<String, String> leftTo = new LinkedHashMap<>();
        Map<String, String> kept = new LinkedHashMap<>();
        for (String module : CoreModules.ALL) {
            if (!config.moduleEnabled(module)) {
                disabled.put(module, "it is switched off in config.yml");
                continue;
            }
            CompatibilityMode mode = compatibility.mode(module);
            if (mode == CompatibilityMode.OFF) {
                disabled.put(module, "compatibility." + module + " is off");
                continue;
            }
            String system = REQUIRED_SYSTEMS.get(module);
            if (system != null && !config.systemEnabled(system)) {
                disabled.put(module, "the " + system + " system is disabled");
                continue;
            }
            Optional<String> rival = rival(module, pluginInstalled);
            if (rival.isEmpty()) {
                continue;
            }
            if (mode == CompatibilityMode.KEEP) {
                kept.put(module, rival.get());
                continue;
            }
            disabled.put(module, rival.get() + " is installed (set compatibility." + module + " to keep to keep it)");
            leftTo.put(module, rival.get());
        }
        for (String module : CoreModules.ALL) {
            String required = REQUIRED_MODULES.get(module);
            if (required != null && !disabled.containsKey(module) && disabled.containsKey(required)) {
                disabled.put(module, "it needs the " + required + " module, which is off");
            }
        }
        return new ModuleState(disabled, leftTo, kept, compatibility);
    }

    public static List<String> rivals(String module) {
        return CONFLICTS.getOrDefault(module, List.of());
    }

    private static Optional<String> rival(String module, Predicate<String> pluginInstalled) {
        return rivals(module).stream().filter(pluginInstalled).findFirst();
    }

    public boolean enabled(String module) {
        return !disabled.containsKey(module);
    }

    public Map<String, String> disabledReasons() {
        return disabled;
    }

    public Map<String, String> leftTo() {
        return leftTo;
    }

    public Map<String, String> kept() {
        return kept;
    }

    public CompatibilityMode mode(String module) {
        return compatibility.mode(module);
    }

    public boolean travelEnabled() {
        return CoreModules.TRAVEL.stream().anyMatch(this::enabled);
    }

    public List<String> enabledModules() {
        return CoreModules.ALL.stream().filter(this::enabled).toList();
    }
}
