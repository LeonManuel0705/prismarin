package net.prismarin.core.compat;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Optional;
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
        List<String> economies = economyRivals();
        settleVault(economies);
        boolean changed = settleEconomyCommands(economies);
        List<LabelClaim> claims = CommandLabels.settle(commandMap().getKnownCommands(), CommandLabels::prismarin,
                compatibility::keeps);
        compatibility.labels(claims);
        changed |= claims.stream().anyMatch(claim -> !claim.kept());
        if (changed) {
            plugin.getServer().getOnlinePlayers().forEach(Player::updateCommands);
        }
    }

    private List<String> economyRivals() {
        if (!VaultBridge.available(plugin)) {
            return List.of();
        }
        return VaultBridge.otherProviders(plugin);
    }

    private void settleVault(List<String> rivals) {
        if (!modules.enabled(CoreModules.VAULT) || rivals.isEmpty() || !VaultBridge.registered(plugin)) {
            return;
        }
        CompatibilityMode mode = modules.mode(CoreModules.VAULT);
        Optional<String> rival = Compatibility.stepBack(mode, rivals);
        if (rival.isEmpty()) {
            compatibility.keptLater(CoreModules.VAULT, rivals.getFirst());
            return;
        }
        VaultBridge.unregister(plugin);
        compatibility.leftLater(CoreModules.VAULT, rival.get());
        plugin.getLogger().info(rival.get() + " is the Vault economy, PRISMARIN no longer registers as one"
                + " (set compatibility.vault to keep to stay the Vault economy)");
    }

    private boolean settleEconomyCommands(List<String> rivals) {
        if (!modules.enabled(CoreModules.ECONOMY_COMMANDS) || rivals.isEmpty()) {
            return false;
        }
        Optional<String> rival = Compatibility.stepBack(modules.mode(CoreModules.ECONOMY_COMMANDS), rivals);
        if (rival.isEmpty()) {
            compatibility.keptLater(CoreModules.ECONOMY_COMMANDS, rivals.getFirst());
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

    private CommandMap commandMap() {
        return plugin.getServer().getCommandMap();
    }
}
