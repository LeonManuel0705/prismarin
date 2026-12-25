// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.admin.ReloadResult;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.storage.ProfileStorage;
import net.prismarin.shared.storage.StorageMigration;
import net.prismarin.velocity.compat.ModuleConflicts;
import net.prismarin.velocity.compat.ProxyCompatibility;
import net.prismarin.velocity.discord.DiscordCommand;
import net.prismarin.velocity.platform.ProxyPlatform;

public final class ProxyInfoCommand implements SimpleCommand {

    static final String INFO_PERMISSION = "prismarin.admin.info";
    static final String COMPAT = "compat";

    private final AdminContext context;
    private final Path dataDirectory;
    private final String version;
    private final OperatorRegistry operators;
    private final Consumer<Collection<String>> libraries;
    private final ProxyPlatform platform;
    private final ProxyCompatibility compatibility;
    private final DiscordCommand discord;

    public ProxyInfoCommand(AdminContext context, Path dataDirectory, String version, OperatorRegistry operators,
                            Consumer<Collection<String>> libraries, ProxyPlatform platform,
                            ProxyCompatibility compatibility, DiscordCommand discord) {
        this.context = context;
        this.dataDirectory = dataDirectory;
        this.version = version;
        this.operators = operators;
        this.libraries = libraries;
        this.platform = platform;
        this.compatibility = compatibility;
        this.discord = discord;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reload(source);
            return;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase(DiscordCommand.NAME)) {
            if (context.allowed(source, ProxyPlatform.RELOAD_PERMISSION)) {
                discord.run(source, args);
            }
            return;
        }
        if (!context.allowed(source, INFO_PERMISSION)) {
            return;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("migrate")) {
            migrate(source, args[1], args[2]);
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase(COMPAT)) {
            compat(source);
            return;
        }
        CoreConfig config = context.services().config();
        context.send(source, "admin.info-header", Placeholder.unparsed("version", version),
                Placeholder.unparsed("server", config.serverId()));
        context.send(source, "admin.info-storage", Placeholder.unparsed("storage", config.storageMode().name()),
                Placeholder.unparsed("bus", context.services().messageBus().getClass().getSimpleName()));
        context.send(source, "admin.info-systems", Placeholder.unparsed("systems",
                String.join(", ", context.services().enabledSystems().stream().sorted().toList())));
        context.send(source, "admin.info-players",
                Placeholder.unparsed("players", String.valueOf(context.proxy().getPlayerCount())),
                Placeholder.unparsed("servers", String.valueOf(context.proxy().getAllServers().size())),
                Placeholder.unparsed("vanished", String.valueOf(context.vanish().count())),
                Placeholder.unparsed("operators", operators == null ? "-" : String.valueOf(operators.count())));
    }

    private void compat(CommandSource source) {
        ModuleConflicts modules = compatibility.modules();
        Map<String, String> skipped = compatibility.commands().skipped();
        Map<String, Set<String>> servers = compatibility.backends().reports();
        if (compatibility.quiet() && servers.isEmpty()) {
            context.send(source, "admin.compat-none");
            return;
        }
        context.send(source, "admin.compat-header");
        modules.steppedBack().forEach((module, plugin) -> context.send(source, "admin.compat-module",
                Placeholder.unparsed("module", module), Placeholder.unparsed("plugin", plugin)));
        modules.kept().forEach((module, plugin) -> context.send(source, "admin.compat-kept",
                Placeholder.unparsed("module", module), Placeholder.unparsed("plugin", plugin)));
        modules.keptCommands().forEach(module -> context.send(source, "admin.compat-kept-commands",
                Placeholder.unparsed("module", module)));
        modules.undetected().forEach((module, plugin) -> context.send(source, "admin.compat-undetected",
                Placeholder.unparsed("module", module), Placeholder.unparsed("plugin", plugin)));
        modules.off().forEach(module -> context.send(source, "admin.compat-off",
                Placeholder.unparsed("module", module)));
        skipped.forEach((name, plugin) -> context.send(source, "admin.compat-command",
                Placeholder.unparsed("command", name), Placeholder.unparsed("plugin", plugin)));
        servers.forEach((server, labels) -> context.send(source, "admin.compat-server",
                Placeholder.unparsed("server", server), Placeholder.unparsed("commands",
                        labels.stream().map(label -> "/" + label).collect(Collectors.joining(", ")))));
        if (!modules.steppedBack().isEmpty()) {
            context.send(source, "admin.compat-hint");
        }
    }

    private void reload(CommandSource source) {
        if (!context.allowed(source, ProxyPlatform.RELOAD_PERMISSION)) {
            return;
        }
        String actor = source instanceof Player player ? player.getUsername() : "console";
        ReloadResult result = platform.reload(actor);
        context.send(source, "admin.reload-done", Placeholder.unparsed("parts", String.join(", ", result.reloaded())));
        result.failed().forEach((part, reason) -> context.send(source, "admin.reload-failed",
                Placeholder.unparsed("part", part), Placeholder.unparsed("reason", reason)));
        context.send(source, "admin.reload-restart");
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length <= 1) {
            return StaffCommands.filter(actions(invocation.source()), args.length == 0 ? "" : args[0]);
        }
        if (args.length <= 3 && args[0].equalsIgnoreCase("migrate")
                && invocation.source().hasPermission(INFO_PERMISSION)) {
            return StaffCommands.filter(Stream.of(CoreConfig.StorageMode.values()).map(Enum::name).toList(),
                    args[args.length - 1]);
        }
        if (args[0].equalsIgnoreCase(DiscordCommand.NAME)
                && invocation.source().hasPermission(ProxyPlatform.RELOAD_PERMISSION)) {
            return discord.suggest(args);
        }
        return List.of();
    }

    static List<String> actions(CommandSource source) {
        List<String> actions = new ArrayList<>();
        if (source.hasPermission(INFO_PERMISSION)) {
            actions.add("info");
            actions.add("migrate");
            actions.add(COMPAT);
        }
        if (source.hasPermission(ProxyPlatform.RELOAD_PERMISSION)) {
            actions.add("reload");
            actions.add(DiscordCommand.NAME);
        }
        return List.copyOf(actions);
    }

    private void migrate(CommandSource source, String fromName, String toName) {
        if (!(source instanceof ConsoleCommandSource)) {
            context.send(source, "admin.migrate-console");
            return;
        }
        CoreConfig.StorageMode from;
        CoreConfig.StorageMode to;
        try {
            from = CoreConfig.StorageMode.valueOf(normalize(fromName));
            to = CoreConfig.StorageMode.valueOf(normalize(toName));
        } catch (IllegalArgumentException e) {
            context.send(source, "admin.migrate-usage", Placeholder.unparsed("modes",
                    Stream.of(CoreConfig.StorageMode.values()).map(Enum::name).collect(Collectors.joining(", "))));
            return;
        }
        if (from == to) {
            context.send(source, "admin.migrate-same");
            return;
        }
        context.send(source, "admin.migrate-start", Placeholder.unparsed("from", from.name()),
                Placeholder.unparsed("to", to.name()));
        CoreConfig config = context.services().config();
        Thread.ofVirtual().start(() -> {
            try {
                libraries.accept(List.of(from.name(), to.name()));
            } catch (RuntimeException e) {
                context.send(source, "admin.migrate-failed",
                        Placeholder.unparsed("reason", String.valueOf(e.getMessage())));
                return;
            }
            try (ProfileStorage sourceStorage = ProfileStorage.create(config.withStorageMode(from), dataDirectory);
                 ProfileStorage target = ProfileStorage.create(config.withStorageMode(to), dataDirectory)) {
                StorageMigration.Result result = StorageMigration.run(sourceStorage, target);
                context.send(source, "admin.migrate-done",
                        Placeholder.unparsed("profiles", String.valueOf(result.profiles())),
                        Placeholder.unparsed("balances", String.valueOf(result.balances())),
                        Placeholder.unparsed("documents", String.valueOf(result.documents())),
                        Placeholder.unparsed("to", to.name()));
            } catch (RuntimeException e) {
                context.send(source, "admin.migrate-failed",
                        Placeholder.unparsed("reason", String.valueOf(e.getMessage())));
            }
        });
    }

    private static String normalize(String mode) {
        String upper = mode.toUpperCase(Locale.ROOT);
        return upper.equals("MARIADB") ? "MYSQL" : upper;
    }
}
