// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.PluginDescription;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;
import net.prismarin.velocity.ProxyModules;
import org.slf4j.Logger;

public final class ProxyCommands implements CommandRoutes {

    public static final Set<String> VELOCITY_COMMANDS = Set.of("velocity", "server", "glist", "send", "shutdown");
    public static final String UNKNOWN_OWNER = "another plugin";
    public static final List<String> YIELDING_MODULES = List.of(ProxyModules.FRIENDS, ProxyModules.PARTY,
            ProxyModules.PRIVATE_MESSAGES, ProxyModules.CLANS, ProxyModules.VOTES);

    private static final String VELOCITY_ID = "velocity";
    private static final String KEPT = "the module is set to keep";
    private static final String UNDETECTED = "compatibility.auto-detect is false";

    private final CommandManager commands;
    private final Object plugin;
    private final Function<Object, Optional<PluginContainer>> plugins;
    private final BackendCommands backends;
    private final CompatibilitySettings settings;
    private final Logger logger;
    private final Map<String, List<String>> groups = new ConcurrentHashMap<>();
    private final Map<String, String> skipped = new ConcurrentSkipListMap<>();
    private final Map<String, String> takenBack = new ConcurrentSkipListMap<>();
    private final Map<String, String> takenBackUndetected = new ConcurrentSkipListMap<>();
    private final Set<String> yielding = ConcurrentHashMap.newKeySet();

    public ProxyCommands(CommandManager commands, Object plugin, Function<Object, Optional<PluginContainer>> plugins,
                         BackendCommands backends, CompatibilitySettings settings, Logger logger) {
        this.commands = commands;
        this.plugin = plugin;
        this.plugins = plugins;
        this.backends = backends;
        this.settings = settings;
        this.logger = logger;
    }

    public List<String> register(List<String> names, SimpleCommand command) {
        return register(names, command, false, null);
    }

    public List<String> register(String module, List<String> names, SimpleCommand command) {
        return register(names, command, false, takeBack(module));
    }

    public List<String> registerYielding(String module, List<String> names, SimpleCommand command) {
        if (!YIELDING_MODULES.contains(module)) {
            throw new IllegalArgumentException(module + " is not in YIELDING_MODULES, so an update from 1.1 would"
                    + " not keep it");
        }
        return register(names, command, settings.autoDetect() && settings.mode(module) == CompatibilityMode.AUTO,
                takeBack(module));
    }

    private String takeBack(String module) {
        CompatibilityMode mode = settings.mode(module);
        if (mode == CompatibilityMode.KEEP) {
            return KEPT;
        }
        return mode == CompatibilityMode.AUTO && !settings.autoDetect() ? UNDETECTED : null;
    }

    private List<String> register(List<String> names, SimpleCommand command, boolean yields, String takeBack) {
        List<String> requested = names.stream().map(name -> name.toLowerCase(Locale.ROOT)).distinct().toList();
        List<String> free = new ArrayList<>();
        for (String name : requested) {
            Optional<String> owner = owner(name);
            if (owner.isPresent() && takeBack != null) {
                (KEPT.equals(takeBack) ? takenBack : takenBackUndetected).put(name, owner.get());
                logger.info("Taking /{} back from {}, {}", name, owner.get(), takeBack);
                free.add(name);
            } else if (owner.isPresent()) {
                skipped.put(name, owner.get());
                logger.info("Leaving /{} to {}, which already registered it", name, owner.get());
            } else {
                free.add(name);
            }
        }
        if (free.isEmpty()) {
            return List.of();
        }
        List<String> registered = List.copyOf(free);
        if (yields) {
            for (String name : registered) {
                BrigadierCommand alias = YieldingCommand.create(name, command, this::yields);
                commands.register(commands.metaBuilder(alias).plugin(plugin).build(), alias);
            }
            yielding.addAll(registered);
            backends.watch(registered);
        } else {
            commands.register(commands.metaBuilder(registered.getFirst())
                    .aliases(registered.subList(1, registered.size()).toArray(String[]::new))
                    .plugin(plugin)
                    .build(), command);
        }
        requested.forEach(name -> groups.put(name, registered));
        return registered;
    }

    Optional<String> owner(String name) {
        CommandMeta meta = commands.getCommandMeta(name);
        if (meta == null) {
            return commands.hasCommand(name) ? Optional.of(UNKNOWN_OWNER) : Optional.empty();
        }
        Object owner = meta.getPlugin();
        if (owner == plugin) {
            return Optional.empty();
        }
        if (owner == null) {
            return Optional.of(UNKNOWN_OWNER);
        }
        Optional<PluginDescription> description = plugins.apply(owner).map(PluginContainer::getDescription);
        if (VELOCITY_COMMANDS.contains(name) && description.map(PluginDescription::getId).filter(VELOCITY_ID::equals)
                .isPresent()) {
            return Optional.empty();
        }
        return Optional.of(description.map(found -> found.getName().orElse(found.getId()))
                .orElseGet(() -> owner.getClass().getSimpleName()));
    }

    public boolean ours(String label) {
        CommandMeta meta = commands.getCommandMeta(label);
        return meta != null && meta.getPlugin() == plugin;
    }

    public boolean yields(CommandSource source, String label) {
        if (!(source instanceof Player player) || !yielding.contains(label)) {
            return false;
        }
        return player.getCurrentServer()
                .map(connection -> backends.owned(connection.getServerInfo().getName(), label))
                .orElse(false);
    }

    @Override
    public Optional<String> route(CommandSource viewer, String command) {
        String body = command.startsWith("/") ? command.substring(1) : command;
        int space = body.indexOf(' ');
        String label = (space < 0 ? body : body.substring(0, space)).toLowerCase(Locale.ROOT);
        String rest = space < 0 ? "" : body.substring(space);
        List<String> candidates = new ArrayList<>();
        candidates.add(label);
        candidates.addAll(groups.getOrDefault(label, List.of()));
        for (String candidate : candidates) {
            if (ours(candidate) && !yields(viewer, candidate)) {
                return Optional.of("/" + candidate + rest);
            }
        }
        return Optional.empty();
    }

    public Map<String, String> skipped() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(skipped));
    }

    public Map<String, String> takenBack() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(takenBack));
    }

    public Map<String, String> takenBackUndetected() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(takenBackUndetected));
    }

    public Set<String> yielding() {
        return Set.copyOf(yielding);
    }
}
