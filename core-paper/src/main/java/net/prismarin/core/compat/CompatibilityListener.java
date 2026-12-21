package net.prismarin.core.compat;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.bridge.VaultBridge;
import net.prismarin.core.command.BalanceCommand;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

@Singleton
public final class CompatibilityListener implements Listener {

    private final PrismarinCorePlugin plugin;
    private final Compatibility compatibility;
    private final ModuleState modules;

    @Inject
    public CompatibilityListener(PrismarinCorePlugin plugin, Compatibility compatibility, ModuleState modules) {
        this.plugin = plugin;
        this.compatibility = compatibility;
        this.modules = modules;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onServerLoad(ServerLoadEvent event) {
        settle();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            settle();
            plugin.getLogger().info(String.join(System.lineSeparator(), compatibility.summary(
                    plugin.getServer().getPluginManager().getPlugin(CommandLabels.LOBBY_PLUGIN) != null)));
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
        if (changed) {
            plugin.getServer().getOnlinePlayers().forEach(Player::updateCommands);
        }
    }

    private void settleVault() {
        if (!modules.enabled(CoreModules.VAULT)) {
            return;
        }
        CompatibilityMode mode = modules.mode(CoreModules.VAULT);
        for (VaultBridge.Api api : VaultBridge.apis(plugin)) {
            List<String> rivals = VaultBridge.otherProviders(plugin, api);
            if (rivals.isEmpty() || !VaultBridge.registered(plugin, api)) {
                continue;
            }
            Optional<String> rival = Compatibility.stepBack(mode, rivals);
            if (rival.isEmpty()) {
                compatibility.keptLater(CoreModules.VAULT, rivals.getFirst());
                continue;
            }
            VaultBridge.unregister(plugin, api);
            compatibility.leftLater(CoreModules.VAULT, rival.get());
            plugin.getLogger().info(rival.get() + " is the " + api.label() + " economy, PRISMARIN no longer"
                    + " registers as one there (set compatibility.vault to keep to stay the Vault economy)");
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
