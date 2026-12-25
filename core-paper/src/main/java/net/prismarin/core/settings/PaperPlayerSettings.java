// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.settings.PlayerSetting;
import net.prismarin.core.api.settings.PlayerSettingChangedEvent;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.core.api.settings.SettingGroup;
import net.prismarin.core.api.settings.SettingStore;
import net.prismarin.core.api.settings.SettingUnavailableException;
import org.bukkit.Material;
import org.bukkit.entity.Player;

@Singleton
public final class PaperPlayerSettings implements PlayerSettingsService {

    private final PrismarinCorePlugin plugin;
    private final ProfileService profiles;
    private final ModuleState modules;
    private final EventBus events;
    private final Provider<SettingsMenu> menu;
    private final KeyedRegistry<PlayerSetting> settings = new KeyedRegistry<>("setting", PlayerSetting::key,
            PlayerSetting::order);
    private final KeyedRegistry<SettingGroup> groups = new KeyedRegistry<>("setting group", SettingGroup::key,
            SettingGroup::order);
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private volatile SettingsFile file;

    @Inject
    public PaperPlayerSettings(PrismarinCorePlugin plugin, ProfileService profiles, ModuleState modules,
                               EventBus events, Provider<SettingsMenu> menu) {
        this.plugin = plugin;
        this.profiles = profiles;
        this.modules = modules;
        this.events = events;
        this.menu = menu;
        this.file = SettingsFile.defaults();
        groups.register(SettingGroup.of(GROUP_SOCIAL, 0, Material.TOTEM_OF_UNDYING));
        groups.register(SettingGroup.of(GROUP_CHAT, 100, Material.WRITABLE_BOOK));
        groups.register(SettingGroup.of(GROUP_GAME, 200, Material.COMPASS));
    }

    public void start() {
        reload();
    }

    public void reload() {
        SettingsFile fresh = SettingsFile.load(dataFile());
        fresh.problems().forEach(problem -> plugin.getLogger().warning(SettingsFile.FILE_NAME + ": " + problem));
        file = fresh;
    }

    public SettingsFile file() {
        return file;
    }

    @Override
    public Subscription register(PlayerSetting setting) {
        Subscription subscription = settings.register(setting);
        reported.remove(setting.key());
        return subscription;
    }

    @Override
    public Subscription registerGroup(SettingGroup group) {
        return groups.register(group);
    }

    @Override
    public Optional<PlayerSetting> setting(String key) {
        return settings.get(key);
    }

    @Override
    public List<PlayerSetting> settings() {
        return settings.values();
    }

    @Override
    public List<SettingGroup> groups() {
        return groups.values();
    }

    public List<SettingGroup> menuGroups() {
        List<SettingGroup> registered = groups.values();
        List<String> order = SettingRules.groupOrder(registered.stream().map(SettingGroup::key).toList(),
                file.groupOrder());
        return order.stream().flatMap(key -> groups.get(key).stream()).toList();
    }

    public String groupOf(PlayerSetting setting) {
        return SettingRules.group(setting.group(), groups.values().stream().map(SettingGroup::key).toList(),
                GROUP_GAME);
    }

    @Override
    public boolean visible(Player player, String key) {
        return setting(key).map(setting -> visible(player, setting)).orElse(false);
    }

    public boolean visible(Player player, PlayerSetting setting) {
        if (!SettingRules.visible(setting.key(), setting.permission(), setting.module(), file.hidden(),
                player::hasPermission, modules::enabled)) {
            return false;
        }
        return guarded(setting, () -> setting.condition().test(player)).orElse(false);
    }

    public List<PlayerSetting> visible(Player player) {
        return settings.values().stream().filter(setting -> visible(player, setting)).toList();
    }

    public boolean socialVisible(String key) {
        return SettingRules.socialVisible(key, file.hidden());
    }

    public List<String> options(Player player, PlayerSetting setting) {
        return SettingValues.clean(guarded(setting, () -> setting.options().apply(player)).orElse(List.of()));
    }

    public String fallback(Player player, PlayerSetting setting, List<String> options) {
        return SettingValues.fallback(options, guarded(setting, () -> setting.defaultOption().apply(player))
                .orElse(null));
    }

    public CompletableFuture<String> load(Player player, PlayerSetting setting, List<String> options) {
        if (options.isEmpty()) {
            return CompletableFuture.failedFuture(new SettingUnavailableException("no options for "
                    + player.getName()));
        }
        String fallback = fallback(player, setting, options);
        return stored(player, setting)
                .thenApply(stored -> SettingValues.resolve(options, stored.orElse(null), fallback))
                .whenComplete((value, error) -> report(setting, error));
    }

    public CompletableFuture<String> change(Player player, PlayerSetting setting, String option,
                                            PlayerSettingChangedEvent.Source source) {
        List<String> options = options(player, setting);
        if (!options.contains(option)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("'" + option
                    + "' is none of the options " + options + " of the setting " + setting.key()));
        }
        String fallback = fallback(player, setting, options);
        UUID uuid = player.getUniqueId();
        return load(player, setting, options)
                .thenCompose(previous -> save(player, setting, option, fallback).thenApply(unused -> previous))
                .thenCompose(previous -> onMain(() -> {
                    if (!previous.equals(option)) {
                        events.publish(new PlayerSettingChangedEvent(uuid, setting.key(), previous, option, source));
                    }
                    return option;
                }))
                .whenComplete((value, error) -> report(setting, error));
    }

    @Override
    public CompletableFuture<String> value(Player player, String key) {
        return find(key).map(setting -> load(player, setting, options(player, setting)))
                .orElseGet(() -> unknown(key));
    }

    @Override
    public CompletableFuture<String> set(Player player, String key, String option) {
        Objects.requireNonNull(player, "player");
        return find(key).map(setting -> change(player, setting, option, PlayerSettingChangedEvent.Source.API))
                .orElseGet(() -> unknown(key));
    }

    @Override
    public CompletableFuture<String> cycle(Player player, String key) {
        Objects.requireNonNull(player, "player");
        return find(key).map(setting -> {
            List<String> options = options(player, setting);
            return load(player, setting, options).thenCompose(current -> onMain(() -> current))
                    .thenCompose(current -> change(player, setting, SettingValues.next(options, current),
                            PlayerSettingChangedEvent.Source.API));
        }).orElseGet(() -> unknown(key));
    }

    @Override
    public void open(Player player) {
        open(player, null);
    }

    @Override
    public void open(Player player, Consumer<Player> back) {
        Objects.requireNonNull(player, "player");
        if (plugin.getServer().isPrimaryThread()) {
            menu.get().open(player, back);
        } else {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    menu.get().open(player, back);
                }
            });
        }
    }

    private Optional<PlayerSetting> find(String key) {
        return settings.get(key);
    }

    private static <T> CompletableFuture<T> unknown(String key) {
        return CompletableFuture.failedFuture(new IllegalArgumentException("there is no setting '" + key + "'"));
    }

    private CompletableFuture<Optional<String>> stored(Player player, PlayerSetting setting) {
        Optional<SettingStore> custom = setting.store();
        if (custom.isPresent()) {
            return call(() -> custom.get().load(player))
                    .thenApply(value -> value == null ? Optional.<String>empty() : value);
        }
        return profiles.getCached(player.getUniqueId())
                .map(profile -> CompletableFuture.completedFuture(
                        ProfileSettingMapping.read(profile.getSettings(), setting.profileKey())))
                .orElseGet(() -> CompletableFuture.failedFuture(new SettingUnavailableException(
                        "the profile of " + player.getName() + " is not loaded")));
    }

    private CompletableFuture<Void> save(Player player, PlayerSetting setting, String option, String fallback) {
        Optional<SettingStore> custom = setting.store();
        if (custom.isPresent()) {
            return call(() -> custom.get().save(player, option));
        }
        return profiles.modify(player.getUniqueId(), profile -> ProfileSettingMapping.write(profile.getSettings(),
                setting.profileKey(), option, fallback)).thenApply(profile -> null);
    }

    private <T> CompletableFuture<T> onMain(Supplier<T> action) {
        if (plugin.getServer().isPrimaryThread() || !plugin.isEnabled()) {
            return call(() -> CompletableFuture.completedFuture(action.get()));
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            try {
                result.complete(action.get());
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    private static <T> CompletableFuture<T> call(Supplier<CompletableFuture<T>> action) {
        try {
            CompletableFuture<T> future = action.get();
            return future == null ? CompletableFuture.failedFuture(new IllegalStateException("no answer")) : future;
        } catch (RuntimeException | LinkageError e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private <T> Optional<T> guarded(PlayerSetting setting, Supplier<T> action) {
        try {
            return Optional.ofNullable(action.get());
        } catch (RuntimeException | LinkageError e) {
            report(setting, e);
            return Optional.empty();
        }
    }

    private void report(PlayerSetting setting, Throwable error) {
        Throwable cause = unwrap(error);
        if (cause == null || cause instanceof SettingUnavailableException
                || cause instanceof IllegalArgumentException) {
            return;
        }
        if (reported.add(setting.key())) {
            plugin.getLogger().log(Level.WARNING, "The setting '" + setting.key() + "' failed", cause);
        }
    }

    static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private Path dataFile() {
        return plugin.getDataFolder().toPath().resolve(SettingsFile.FILE_NAME);
    }
}
