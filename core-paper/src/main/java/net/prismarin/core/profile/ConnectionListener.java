// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import com.destroystokyo.paper.event.player.PlayerClientOptionsChangeEvent;
import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.permission.PermissionSnapshots;
import net.prismarin.core.scoreboard.PlayerBoards;
import net.prismarin.core.scoreboard.SidebarManager;
import net.prismarin.core.tablist.TablistManager;
import net.prismarin.core.vanish.VanishService;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

@Singleton
public final class ConnectionListener implements Listener {

    private static final long LOAD_TIMEOUT_SECONDS = 10L;

    private final PrismarinCorePlugin plugin;
    private final ProfileService profiles;
    private final LocaleService locale;
    private final CoreConfig config;
    private final SidebarManager sidebar;
    private final TablistManager tablist;
    private final PlayerBoards boards;
    private final PermissionSnapshots snapshots;
    private final ModuleState modules;
    private final VanishService vanish;
    private final FirstJoins firstJoins;
    private final LoginSessions sessions = new LoginSessions(this::unload);
    private final Set<AsyncPlayerPreLoginEvent> logins = ConcurrentHashMap.newKeySet();
    private final Set<UUID> leavingHidden = ConcurrentHashMap.newKeySet();

    @Inject
    public ConnectionListener(PrismarinCorePlugin plugin, ProfileService profiles, LocaleService locale,
                              CoreConfig config, SidebarManager sidebar, TablistManager tablist,
                              PlayerBoards boards, PermissionSnapshots snapshots, ModuleState modules,
                              VanishService vanish, FirstJoins firstJoins) {
        this.plugin = plugin;
        this.profiles = profiles;
        this.locale = locale;
        this.config = config;
        this.sidebar = sidebar;
        this.tablist = tablist;
        this.boards = boards;
        this.snapshots = snapshots;
        this.modules = modules;
        this.vanish = vanish;
        this.firstJoins = firstJoins;
    }

    // After a /reload the players are online already, no login loads their profiles.
    public void resume() {
        List<CompletableFuture<?>> loading = new ArrayList<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            sessions.joined(player.getUniqueId());
            snapshots.refresh(player);
            loading.add(profiles.load(player.getUniqueId(), player.getName()));
        }
        if (loading.isEmpty()) {
            return;
        }
        try {
            CompletableFuture.allOf(loading.toArray(CompletableFuture[]::new))
                    .get(LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            unloaded("every player who is online", e);
        }
    }

    private void unloaded(String whose, Exception e) {
        if (e instanceof TimeoutException) {
            plugin.getLogger().warning("Could not load the profile of " + whose + ", the storage did not answer within "
                    + LOAD_TIMEOUT_SECONDS + " s");
        } else {
            plugin.getLogger().log(Level.WARNING, "Could not load the profile of " + whose, e.getCause());
        }
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        logins.add(event);
        sessions.started(event.getUniqueId());
        try {
            profiles.load(event.getUniqueId(), event.getName()).get(LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            disallow(event);
        } catch (ExecutionException | TimeoutException e) {
            unloaded(event.getName(), e);
            disallow(event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLoginResult(AsyncPlayerPreLoginEvent event) {
        if (logins.remove(event) && event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            sessions.refused(event.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onConnectionClose(PlayerConnectionCloseEvent event) {
        sessions.closed(event.getPlayerUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinStart(PlayerJoinEvent event) {
        sessions.joined(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        snapshots.refresh(event.getPlayer());
        if (modules.enabled(CoreModules.TABLIST)) {
            tablist.handleJoin(event.getPlayer());
        }
        sidebar.handleJoin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinLine(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        boolean firstJoin = firstJoins.consume(player.getUniqueId(), player.hasPlayedBefore());
        boolean hidden = vanish.hidden(player);
        if (modules.enabled(CoreModules.JOIN_MESSAGES) && JoinLines.announce(hidden, event.joinMessage())) {
            event.joinMessage(null);
            broadcast(firstJoin ? "join.first-message" : "join.message", player.getName(), null);
        } else if (hidden) {
            event.joinMessage(null);
        }
    }

    @EventHandler
    public void onClientOptions(PlayerClientOptionsChangeEvent event) {
        String language = languageOf(event.getLocale());
        if (language.isEmpty()) {
            return;
        }
        profiles.getCached(event.getPlayer().getUniqueId()).ifPresent(profile -> {
            if (!Boolean.parseBoolean(profile.getSettings().get(PlayerProfile.SETTING_LOCALE_OVERRIDE))) {
                profile.setLocale(language);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuitStart(PlayerQuitEvent event) {
        if (vanish.hidden(event.getPlayer())) {
            leavingHidden.add(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuitLine(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        boolean hidden = leavingHidden.remove(player.getUniqueId()) | vanish.hidden(player);
        if (modules.enabled(CoreModules.JOIN_MESSAGES) && JoinLines.announce(hidden, event.quitMessage())) {
            event.quitMessage(null);
            broadcast("quit.message", player.getName(), player.getUniqueId());
        } else if (hidden) {
            event.quitMessage(null);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        sidebar.handleQuit(player);
        if (modules.enabled(CoreModules.TABLIST)) {
            tablist.handleQuit(player);
        }
        boards.remove(player.getUniqueId());
        snapshots.forget(player.getUniqueId());
        if (!sessions.quit(player.getUniqueId())) {
            profiles.getCached(player.getUniqueId())
                    .ifPresent(profile -> report(player.getUniqueId(), profiles.save(profile)));
        }
    }

    private void broadcast(String key, String playerName, UUID excluded) {
        TagResolver name = Placeholder.unparsed("player", playerName);
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(excluded)) {
                continue;
            }
            viewer.sendMessage(locale.render(key, PlayerLocales.of(viewer, profiles), name));
        }
        plugin.getServer().getConsoleSender().sendMessage(
                locale.render(key, Locale.forLanguageTag(config.defaultLocale()), name));
    }

    private void unload(UUID uuid) {
        report(uuid, profiles.unload(uuid));
    }

    private void report(UUID uuid, CompletableFuture<Void> saved) {
        saved.whenComplete((unused, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save the profile of " + uuid, error);
            }
        });
    }

    private void disallow(AsyncPlayerPreLoginEvent event) {
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                locale.render("join.profile-error", Locale.forLanguageTag(config.defaultLocale())));
    }

    private static String languageOf(String clientLocale) {
        if (clientLocale == null || clientLocale.isEmpty()) {
            return "";
        }
        int separator = clientLocale.indexOf('_');
        String language = separator > 0 ? clientLocale.substring(0, separator) : clientLocale;
        return language.toLowerCase(Locale.ROOT);
    }
}
