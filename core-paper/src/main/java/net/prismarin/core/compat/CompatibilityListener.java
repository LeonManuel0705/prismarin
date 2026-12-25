// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.bridge.VaultBridge;
import net.prismarin.core.command.BalanceCommand;
import net.prismarin.shared.locale.YamlLocaleService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;

@Singleton
public final class CompatibilityListener implements Listener {

    private final PrismarinCorePlugin plugin;
    private final Compatibility compatibility;
    private final ModuleState modules;
    private final LocaleService locale;
    private Map<String, String> routed = Map.of();

    @Inject
    public CompatibilityListener(PrismarinCorePlugin plugin, Compatibility compatibility, ModuleState modules,
                                 LocaleService locale) {
        this.plugin = plugin;
        this.compatibility = compatibility;
        this.modules = modules;
        this.locale = locale;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onServerLoad(ServerLoadEvent event) {
        settle();
        settleNextTick(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onResourcesReloaded(ServerResourcesReloadedEvent event) {
        settleNextTick(false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onServiceRegister(ServiceRegisterEvent event) {
        if (plugin.isEnabled() && event.getProvider().getPlugin() != plugin
                && VaultBridge.economy(event.getProvider().getService())) {
            settleVault();
            compatibility.whenSettled(() -> {
                if (settleEconomyCommands()) {
                    Map<String, Command> known = commandMap().getKnownCommands();
                    compatibility.forget(claim -> !known.containsKey(claim.fallback()));
                    routeTexts();
                    plugin.getServer().getOnlinePlayers().forEach(Player::updateCommands);
                }
            });
        }
    }

    private void settleNextTick(boolean startup) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        scheduler.runTask(plugin, () -> {
            settle();
            scheduler.runTask(plugin, () -> {
                boolean notKept = check();
                if (startup || notKept) {
                    plugin.getLogger().info(String.join(System.lineSeparator(), compatibility.summary(
                            plugin.getServer().getPluginManager().getPlugin(CommandLabels.LOBBY_PLUGIN) != null)));
                }
                compatibility.settled();
            });
        });
    }

    void settle() {
        if (!plugin.isEnabled()) {
            return;
        }
        settleVault();
        boolean changed = settleEconomyCommands();
        List<LabelClaim> claims = CommandLabels.settle(commandMap().getKnownCommands(), CommandLabels::prismarin,
                compatibility::keeps);
        compatibility.labels(claims);
        changed |= claims.stream().anyMatch(claim -> claim.outcome() == LabelClaim.Outcome.LEFT
                || claim.outcome() == LabelClaim.Outcome.TAKEN_BACK);
        stopEssentialsForwarding();
        routeTexts();
        if (changed) {
            plugin.getServer().getOnlinePlayers().forEach(Player::updateCommands);
        }
    }

    boolean check() {
        if (!plugin.isEnabled()) {
            return false;
        }
        List<LabelClaim> checked = CommandLabels.check(commandMap().getKnownCommands(), compatibility.claims(),
                CommandLabels::prismarin);
        compatibility.labels(checked);
        routeTexts();
        return checked.stream().anyMatch(claim -> claim.outcome() == LabelClaim.Outcome.NOT_KEPT);
    }

    private void routeTexts() {
        Map<String, String> routes = compatibility.routes();
        if (routes.equals(routed)) {
            return;
        }
        routed = routes;
        if (locale instanceof YamlLocaleService yaml) {
            yaml.textFilter(CommandLabels.router(routes));
        }
    }

    private void settleVault() {
        if (!modules.enabled(CoreModules.VAULT)) {
            return;
        }
        List<VaultBridge.Api> registered = VaultBridge.apis(plugin).stream()
                .filter(api -> VaultBridge.registered(plugin, api))
                .toList();
        List<String> rivals = VaultBridge.otherProviders(plugin);
        if (registered.isEmpty() || rivals.isEmpty()) {
            return;
        }
        Optional<String> rival = Compatibility.stepBack(modules.mode(CoreModules.VAULT), rivals);
        if (rival.isEmpty()) {
            compatibility.keptLater(CoreModules.VAULT, rivals.getFirst());
            return;
        }
        registered.forEach(api -> VaultBridge.unregister(plugin, api));
        compatibility.leftLater(CoreModules.VAULT, rival.get());
        plugin.getLogger().info(rival.get() + " is the Vault economy, PRISMARIN no longer registers as one on "
                + String.join(" and ", registered.stream().map(VaultBridge.Api::label).toList())
                + ", so the server runs one economy (set compatibility.vault to keep to stay the Vault economy)");
        if (registered.contains(VaultBridge.Api.MODERN)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!VaultBridge.provided(plugin, VaultBridge.Api.MODERN)) {
                    plugin.getLogger().warning(rival.get() + " registers on Vault only, so plugins that only use"
                            + " the VaultUnlocked API find no economy");
                }
            });
        }
    }

    private boolean settleEconomyCommands() {
        if (!modules.enabled(CoreModules.ECONOMY_COMMANDS)) {
            return false;
        }
        List<String> above = VaultBridge.outranking(plugin);
        if (above.isEmpty()) {
            return false;
        }
        Optional<String> rival = Compatibility.stepBack(modules.mode(CoreModules.ECONOMY_COMMANDS), above);
        if (rival.isEmpty()) {
            compatibility.keptLater(CoreModules.ECONOMY_COMMANDS, above.getFirst());
            return false;
        }
        CommandMap map = commandMap();
        boolean changed = false;
        PluginCommand economy = plugin.getCommand("economy");
        if (economy != null && CommandLabels.registered(map, economy)) {
            CommandLabels.unregister(map, economy);
            changed = true;
        }
        List<Command> balances = map.getKnownCommands().values().stream()
                .filter(BalanceCommand.class::isInstance)
                .distinct()
                .toList();
        for (Command balance : balances) {
            CommandLabels.unregister(map, balance);
            changed = true;
        }
        if (changed) {
            compatibility.leftLater(CoreModules.ECONOMY_COMMANDS, rival.get());
        }
        return changed;
    }

    private void stopEssentialsForwarding() {
        PluginManager plugins = plugin.getServer().getPluginManager();
        Plugin essentials = plugins.getPlugin(EssentialsAlternatives.ESSENTIALS);
        if (essentials == null || !essentials.isEnabled()
                || !compatibility.leftTo(name -> essentialsFamily(plugins.getPlugin(name)))) {
            return;
        }
        List<Plugin> prismarin = Stream.of(CommandLabels.CORE_PLUGIN, CommandLabels.LOBBY_PLUGIN)
                .map(plugins::getPlugin)
                .filter(Objects::nonNull)
                .toList();
        EssentialsAlternatives.forget(essentials, prismarin, plugin.getLogger());
    }

    private static boolean essentialsFamily(Plugin other) {
        return other != null && EssentialsAlternatives.family(other.getPluginMeta().getMainClass());
    }

    private CommandMap commandMap() {
        return plugin.getServer().getCommandMap();
    }
}
