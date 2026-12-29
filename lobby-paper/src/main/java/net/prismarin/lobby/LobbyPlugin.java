// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby;

import com.google.inject.Injector;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.stats.StatsApi;
import net.prismarin.core.CoreApi;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.SidebarService;
import net.prismarin.core.compat.CommandLabels;
import net.prismarin.core.compat.Compatibility;
import net.prismarin.core.scoreboard.SidebarManager;
import net.prismarin.lobby.api.LobbyApi;
import net.prismarin.lobby.api.LobbyNpcService;
import net.prismarin.lobby.api.LobbyService;
import net.prismarin.lobby.api.ParkourService;
import net.prismarin.lobby.command.LobbyBuildCommand;
import net.prismarin.lobby.command.SetSpawnCommand;
import net.prismarin.lobby.command.SetVoidCommand;
import net.prismarin.lobby.config.LobbySettings;
import net.prismarin.lobby.config.LobbyUpgrade;
import net.prismarin.lobby.config.LocationsFile;
import net.prismarin.lobby.extension.PaperLobbyService;
import net.prismarin.lobby.jumppad.JumpPadCommand;
import net.prismarin.lobby.jumppad.JumpPads;
import net.prismarin.lobby.leaderboard.LeaderboardCommand;
import net.prismarin.lobby.leaderboard.LeaderboardDisplays;
import net.prismarin.lobby.listener.DoubleJumpListener;
import net.prismarin.lobby.listener.HotbarListener;
import net.prismarin.lobby.listener.JoinListener;
import net.prismarin.lobby.listener.ProtectionListener;
import net.prismarin.lobby.listener.VoidTeleportListener;
import net.prismarin.lobby.network.QueueBoard;
import net.prismarin.lobby.npc.LobbyNpcCommand;
import net.prismarin.lobby.npc.LobbyNpcs;
import net.prismarin.lobby.npc.NpcListener;
import net.prismarin.lobby.npc.PaperLobbyNpcService;
import net.prismarin.lobby.parkour.PaperParkour;
import net.prismarin.lobby.parkour.ParkourCommand;
import net.prismarin.lobby.player.NickedItems;
import net.prismarin.lobby.player.PlayerHiderService;
import net.prismarin.lobby.player.SilentLobbyService;
import net.prismarin.lobby.cosmetics.CosmeticEntries;
import net.prismarin.lobby.joinme.JoinMeEntries;
import net.prismarin.lobby.profile.ProfileEntries;
import net.prismarin.lobby.server.ServerConnector;
import net.prismarin.lobby.sidebar.LobbySidebarProvider;
import net.prismarin.lobby.world.LobbySpawns;
import net.prismarin.lobby.world.LobbyWorlds;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class LobbyPlugin extends JavaPlugin {

    private static final String CORE = "PrismarinCore";

    private Injector injector;
    private Subscription sidebar;
    private LeaderboardDisplays leaderboards;
    private PaperParkour parkour;
    private JumpPads jumpPads;
    private ProfileEntries profileEntries;
    private QueueBoard queues;
    private JoinMeEntries joinMeEntries;
    private CosmeticEntries cosmeticEntries;
    private LobbyNpcs npcs;
    private Subscription spawns;
    private NickedItems nickedItems;

    @Override
    public void onEnable() {
        if (!getServer().getPluginManager().isPluginEnabled(CORE)) {
            getLogger().severe("PrismarinCore is not running, so the lobby stays off too. The reason stands further up"
                    + " in this log. If it says that libraries could not be resolved: the first start needs a"
                    + " connection to the internet (Maven Central) to download them once.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        injector = CoreApi.get().injector().createChildInjector(new LobbyModule(this));
        getServer().getMessenger().registerOutgoingPluginChannel(this, ServerConnector.CHANNEL);
        LobbySettings settings = injector.getInstance(LobbySettings.class);
        settings.warnings().forEach(warning -> getLogger().warning("config.yml: " + warning));
        if (settings.upgrade().warns()) {
            getLogger().warning(String.join(System.lineSeparator(), settings.upgrade().notice()));
        }
        Compatibility compatibility = injector.getInstance(Compatibility.class);
        compatibility.keepCommandsOf(getName(), settings.keepCommands());
        LobbyWorlds worlds = injector.getInstance(LobbyWorlds.class);
        worlds.lockWeather();

        PluginManager pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(injector.getInstance(JoinListener.class), this);
        pluginManager.registerEvents(injector.getInstance(HotbarListener.class), this);
        if (settings.enabled(LobbySettings.PROTECTION)) {
            ProtectionListener protection = injector.getInstance(ProtectionListener.class);
            protection.unknownSpawnRules().forEach(warning -> getLogger().warning("config.yml: " + warning));
            pluginManager.registerEvents(protection, this);
        }
        if (settings.enabled(LobbySettings.VOID_TELEPORT)) {
            pluginManager.registerEvents(injector.getInstance(VoidTeleportListener.class), this);
        }
        if (settings.enabled(LobbySettings.DOUBLE_JUMP)) {
            pluginManager.registerEvents(injector.getInstance(DoubleJumpListener.class), this);
        }
        if (settings.enabled(LobbySettings.PLAYER_HIDER)) {
            pluginManager.registerEvents(injector.getInstance(PlayerHiderService.class), this);
        }
        if (settings.enabled(LobbySettings.SILENT_LOBBY)) {
            pluginManager.registerEvents(injector.getInstance(SilentLobbyService.class), this);
        }

        registerCommand("lobbybuild", injector.getInstance(LobbyBuildCommand.class));
        if (coreOwnsSetSpawn()) {
            removeCommand("setspawn");
        } else {
            registerCommand("setspawn", injector.getInstance(SetSpawnCommand.class));
        }
        registerCommand("setvoid", injector.getInstance(SetVoidCommand.class));
        if (settings.enabled(LobbySettings.LEADERBOARDS) && StatsApi.service().isPresent()) {
            leaderboards = injector.getInstance(LeaderboardDisplays.class);
            leaderboards.start();
            registerCommand("leaderboard", injector.getInstance(LeaderboardCommand.class));
        } else {
            removeCommand("leaderboard");
        }
        if (settings.enabled(LobbySettings.PARKOUR)) {
            parkour = injector.getInstance(PaperParkour.class);
            parkour.start();
            registerCommand("parkour", injector.getInstance(ParkourCommand.class));
        } else {
            removeCommand("parkour");
        }
        if (settings.enabled(LobbySettings.JUMP_PADS)) {
            jumpPads = injector.getInstance(JumpPads.class);
            jumpPads.start();
            registerCommand("jumppad", injector.getInstance(JumpPadCommand.class));
        } else {
            removeCommand("jumppad");
        }
        if (settings.enabled(LobbySettings.PROFILE_MENU)) {
            profileEntries = injector.getInstance(ProfileEntries.class);
            profileEntries.register();
            if (settings.enabled(LobbySettings.COSMETICS)) {
                cosmeticEntries = injector.getInstance(CosmeticEntries.class);
                cosmeticEntries.register();
            }
        }
        if (settings.enabled(LobbySettings.NAVIGATOR)) {
            joinMeEntries = injector.getInstance(JoinMeEntries.class);
            joinMeEntries.register();
        }

        if (settings.enabled(LobbySettings.SIDEBAR)) {
            sidebar = injector.getInstance(SidebarManager.class)
                    .register(injector.getInstance(LobbySidebarProvider.class), SidebarService.LOBBY_PRIORITY);
        }
        if (settings.enabled(LobbySettings.NAVIGATOR) && settings.enabled(LobbySettings.NAVIGATOR_QUEUE)) {
            queues = injector.getInstance(QueueBoard.class);
            queues.start();
        }
        if (settings.enabled(LobbySettings.NPCS)) {
            if (queues == null) {
                queues = injector.getInstance(QueueBoard.class);
                queues.start();
            }
            npcs = injector.getInstance(LobbyNpcs.class);
            npcs.start();
            pluginManager.registerEvents(injector.getInstance(NpcListener.class), this);
            registerCommand("lobbynpc", injector.getInstance(LobbyNpcCommand.class));
            getServer().getServicesManager().register(LobbyNpcService.class,
                    injector.getInstance(PaperLobbyNpcService.class), this, ServicePriority.Normal);
        } else {
            removeCommand("lobbynpc");
        }
        nickedItems = injector.getInstance(NickedItems.class);
        nickedItems.start();
        LobbyService lobby = injector.getInstance(PaperLobbyService.class);
        LobbyApi.register(lobby);
        spawns = CoreApi.get().lobbySpawns().register(injector.getInstance(LobbySpawns.class));
        getServer().getServicesManager().register(LobbyService.class, lobby, this, ServicePriority.Normal);
        if (parkour != null) {
            getServer().getServicesManager().register(ParkourService.class, parkour, this, ServicePriority.Normal);
        }
        getLogger().info("Lobby features " + LobbySettings.ALL.stream().filter(settings::enabled).toList()
                + " in worlds " + worlds.names());
        LocationsFile locations = injector.getInstance(LocationsFile.class);
        locations.warnings().forEach(warning -> getLogger().warning("locations.yml: " + warning));
        compatibility.whenSettled(() -> spawnHints(settings, locations, compatibility));
    }

    private void spawnHints(LobbySettings settings, LocationsFile locations, Compatibility compatibility) {
        if (!isEnabled()) {
            return;
        }
        if (locations.spawns().isEmpty()) {
            getLogger().info("No lobby spawn is set yet, players stay where they join. Use "
                    + compatibility.typed("setspawn") + " in the lobby.");
        } else if (settings.enabled(LobbySettings.VOID_TELEPORT)) {
            locations.spawns().keySet().stream()
                    .filter(world -> locations.voidHeight(world).isEmpty())
                    .forEach(world -> getLogger().info("Void teleport in " + world + " is off until "
                            + compatibility.typed("setvoid") + " <height> is used there"));
        }
    }

    @Override
    public void onDisable() {
        if (injector == null) {
            return;
        }
        if (profileEntries != null) {
            profileEntries.unregister();
            profileEntries = null;
        }
        if (joinMeEntries != null) {
            joinMeEntries.unregister();
            joinMeEntries = null;
        }
        if (cosmeticEntries != null) {
            cosmeticEntries.unregister();
            cosmeticEntries = null;
        }
        if (leaderboards != null) {
            leaderboards.stop();
            leaderboards = null;
        }
        if (npcs != null) {
            npcs.stop();
            npcs = null;
        }
        if (parkour != null) {
            parkour.stop();
            parkour = null;
        }
        if (jumpPads != null) {
            jumpPads.stop();
            jumpPads = null;
        }
        if (spawns != null) {
            spawns.unsubscribe();
            spawns = null;
        }
        if (nickedItems != null) {
            nickedItems.stop();
            nickedItems = null;
        }
        LobbyApi.unregister();
        getServer().getServicesManager().unregisterAll(this);
        if (sidebar != null) {
            sidebar.unsubscribe();
            sidebar = null;
        }
        if (queues != null) {
            queues.stop();
            queues = null;
        }
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
        injector = null;
    }

    Function<String, Optional<String>> upgradeRivals() {
        Map<String, Set<String>> others = new TreeMap<>();
        return command -> {
            PluginCommand own = getCommand(command);
            if (own == null || command.equals("setspawn") && coreOwnsSetSpawn()
                    || command.equals("leaderboard") && StatsApi.service().isEmpty()) {
                return Optional.empty();
            }
            if (others.isEmpty()) {
                others.putAll(otherCommands());
            }
            List<String> labels = new ArrayList<>(own.getAliases());
            labels.add(own.getName());
            return LobbyUpgrade.rival(labels, others);
        };
    }

    private Map<String, Set<String>> otherCommands() {
        List<String> spawnPlugins = ModuleState.rivals(CoreModules.SPAWN);
        Map<String, Set<String>> commands = new TreeMap<>();
        for (Plugin other : getServer().getPluginManager().getPlugins()) {
            if (CommandLabels.PRISMARIN_PLUGINS.contains(other.getName())) {
                continue;
            }
            Set<String> labels = new HashSet<>(LobbyUpgrade.labels(
                    other.getPluginMeta() instanceof PluginDescriptionFile description
                            ? description.getCommands() : Map.of()));
            if (spawnPlugins.contains(other.getName())) {
                labels.add("setspawn");
            }
            commands.put(other.getName(), labels);
        }
        return commands;
    }

    private boolean coreOwnsSetSpawn() {
        PluginCommand plain = getServer().getPluginCommand("setspawn");
        return plain != null && plain.getPlugin() instanceof PrismarinCorePlugin;
    }

    private void removeCommand(String name) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            return;
        }
        CommandLabels.unregister(getServer().getCommandMap(), command);
    }

    private void registerCommand(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            throw new IllegalStateException("command " + name + " is missing from plugin.yml");
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }
}
