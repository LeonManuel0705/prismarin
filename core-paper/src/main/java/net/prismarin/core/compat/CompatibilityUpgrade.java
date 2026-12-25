// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;

public record CompatibilityUpgrade(boolean found, boolean everyModule, Map<String, String> kept) {

    public static final CompatibilityUpgrade NONE = new CompatibilityUpgrade(false, false, Map.of());

    private static final List<String> VAULT_PLUGINS = List.of("Vault", "VaultUnlocked");

    private static final List<String> V1_1_MODULES = List.of(CoreModules.CHAT, CoreModules.TABLIST,
            CoreModules.SIDEBAR, CoreModules.JOIN_MESSAGES, CoreModules.ECONOMY_COMMANDS, CoreModules.NETWORK_MENU,
            CoreModules.PLAY_COMMAND, CoreModules.VANISH, CoreModules.MUTE_ENFORCEMENT, CoreModules.NETEXEC,
            CoreModules.VAULT, CoreModules.PLACEHOLDER_API, CoreModules.LEVEL_COMMANDS, CoreModules.RANK_COMMANDS,
            CoreModules.NICK, CoreModules.STAFF_MODE, CoreModules.ESSENTIALS, CoreModules.CHAT_FILTER,
            CoreModules.STATS, CoreModules.DAILY_REWARDS, CoreModules.VOTE_REWARDS, CoreModules.QUEUE,
            CoreModules.JOINME, CoreModules.COSMETICS);

    private static final Map<String, List<String>> V1_1_CONFLICTS = Map.of(
            CoreModules.TABLIST, List.of("TAB"),
            CoreModules.SIDEBAR, List.of("FeatherBoard", "AnimatedScoreboard", "SimpleScore"),
            CoreModules.CHAT, List.of("EssentialsChat", "ChatControl", "ChatControlRed", "VentureChat", "LPC",
                    "DeluxeChat", "CarbonChat", "ChatManager"),
            CoreModules.NICK, List.of("EazyNick", "NickNamer", "BetterNick"),
            CoreModules.ESSENTIALS, List.of("Essentials", "CMI"),
            CoreModules.CHAT_FILTER, List.of("ChatSentry", "ChatControl", "ChatControlRed"),
            CoreModules.DAILY_REWARDS, List.of("DailyRewards", "DailyRewardsPlus"),
            CoreModules.VOTE_REWARDS, List.of("VotingPlugin", "SuperbVote"),
            CoreModules.COSMETICS, List.of("UltraCosmetics", "ProCosmetics", "GadgetsMenu", "HMCCosmetics"));

    public CompatibilityUpgrade {
        kept = Collections.unmodifiableMap(new LinkedHashMap<>(kept));
    }

    static CompatibilityUpgrade keepEveryModule() {
        return new CompatibilityUpgrade(true, true, Map.of());
    }

    static CompatibilityUpgrade compute(Collection<String> open, Predicate<String> installed) {
        Map<String, String> kept = new LinkedHashMap<>();
        for (String module : open) {
            if (module.equals(CoreModules.VAULT)) {
                VAULT_PLUGINS.stream().filter(installed).findFirst().ifPresent(vault -> kept.put(module, vault));
            } else if (V1_1_MODULES.contains(module)
                    && V1_1_CONFLICTS.getOrDefault(module, List.of()).stream().noneMatch(installed)) {
                ModuleState.rivals(module).stream().filter(installed).findFirst()
                        .ifPresent(rival -> kept.put(module, rival));
            }
        }
        return new CompatibilityUpgrade(true, false, kept);
    }

    public boolean warns() {
        return everyModule || !kept.isEmpty();
    }

    public List<String> notice() {
        List<String> lines = new ArrayList<>();
        if (!found) {
            return lines;
        }
        if (everyModule) {
            lines.add("PRISMARIN 1.2 steps back where another plugin already does the same. This config.yml comes from"
                    + " 1.1 with compatibility.auto-detect: false, so every module was set to keep and stays on as in"
                    + " 1.1.");
        } else if (kept.isEmpty()) {
            lines.add("compatibility.auto-detect from 1.1 was removed from config.yml. None of the installed plugins"
                    + " makes PRISMARIN 1.2 switch off a module that 1.1 kept.");
        } else {
            lines.add("PRISMARIN 1.2 steps back where another plugin already does the same. These modules were set to"
                    + " keep in config.yml, so they stay on as in 1.1:");
            kept.forEach((module, plugin) -> lines.add("  compatibility." + module + ": keep ("
                    + (module.equals(CoreModules.VAULT) ? "PRISMARIN stays the Vault economy, as in 1.1"
                    : plugin + " is installed") + ")"));
        }
        lines.add("A command name that another plugin also registers follows the 1.2 rules: a module on keep keeps"
                + " the name, even where the other plugin registered it first, and a module on auto leaves it to that"
                + " plugin. /prismarin compat lists where each name went.");
        if (warns()) {
            lines.add("To let PRISMARIN step back for a module, set compatibility.<module> to auto in config.yml and"
                    + " restart.");
        }
        return lines;
    }
}
