// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.home.Home;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.home.HomeSettings;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.spawn.SpawnSettings;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.warp.WarpStore;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.command.ConsoleCommandSender;

@Singleton
public final class EssentialsImport {

    public static final String PERMISSION = "prismarin.admin.import";

    static final String FOLDER = "Essentials";
    static final Set<String> PLUGINS = Set.of("Essentials", "EssentialsSpawn");

    private static final String KEY = "admin.import.";
    private static final String UNSET_SERVER_ID = "unknown";
    private static final long PROGRESS_NANOS = TimeUnit.SECONDS.toNanos(10);

    private record Session(Audience sender, Locale language, ImportOptions options, ImportWorlds worlds) {
    }

    private record Warning(String key, String text, List<TagResolver> values) {
    }

    private final ImportHost host;
    private final CoreConfig config;
    private final CompatibilitySettings compatibility;
    private final ServerDirectory directory;
    private final ImportRun.Stores stores;
    private final LocaleService locale;
    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean stopping;

    @Inject
    public EssentialsImport(ImportHost host, CoreConfig config, CompatibilitySettings compatibility,
                            ServerDirectory directory, HomeStore homes, WarpStore warps, SpawnStore spawns,
                            ImportLedger ledger, LocaleService locale, ExecutorService executor) {
        this.host = host;
        this.config = config;
        this.compatibility = compatibility;
        this.directory = directory;
        this.stores = new ImportRun.Stores(homes, warps, spawns, ledger);
        this.locale = locale;
        this.executor = executor;
    }

    public void start(Audience sender, Locale language, ImportOptions options) {
        Session session = new Session(sender, language, options, host.worlds());
        if (config.serverId().isBlank() || config.serverId().strip().equalsIgnoreCase(UNSET_SERVER_ID)) {
            send(session, "server-id");
            return;
        }
        if (!running.compareAndSet(false, true)) {
            send(session, "running");
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    run(session);
                } finally {
                    running.set(false);
                }
            });
        } catch (RejectedExecutionException e) {
            running.set(false);
        }
    }

    public void stop() {
        stopping = true;
    }

    private void run(Session session) {
        EssentialsFiles files = new EssentialsFiles(host.pluginsFolder().resolve(FOLDER));
        if (!files.present()) {
            send(session, "no-folder", value("folder", files.folder()));
            return;
        }
        String currency = config.primaryCurrency().id();
        Path homesFile = host.dataFolder().resolve(HomeSettings.FILE_NAME);
        Path spawnFile = host.dataFolder().resolve(SpawnSettings.FILE_NAME);
        Optional<HomeSettings> homes = HomeSettings.peek(homesFile, currency);
        Optional<SpawnSettings> spawn = SpawnSettings.peek(spawnFile, currency);
        if (homes.isEmpty() || spawn.isEmpty()) {
            send(session, "unreadable", value("file", homes.isEmpty() ? homesFile : spawnFile));
            return;
        }
        ImportRun.Target target = new ImportRun.Target(config.serverId().strip(), scope(homes.get()),
                session.worlds().withLobbies(spawn.get().lobbyWorlds()), spawnFile, currency);
        send(session, session.options().dryRun() ? "dry-start" : "start", value("folder", files.folder()),
                value("server", target.server()));
        notes(session);
        execute(session, files, target);
    }

    private void execute(Session session, EssentialsFiles files, ImportRun.Target target) {
        String failure = null;
        ImportReport report = null;
        List<Warning> warnings = List.of();
        Path list = null;
        try (ImportLog log = ImportLog.open(host.dataFolder(), LocalDateTime.now(), session.options())) {
            list = log.file();
            log.line("EssentialsX import on " + target.server() + " from " + files.folder()
                    + (session.options().dryRun() ? ", dry run, nothing is changed" : "")
                    + (session.options().again() ? ", ignoring earlier imports" : ""));
            report = new ImportReport(log::line);
            try {
                new ImportRun(files, stores, target, session.options(), report, () -> stopping,
                        progress(session, report, log)).run();
            } catch (RuntimeException e) {
                host.logger().log(Level.WARNING, "The EssentialsX import failed", e);
                failure = String.valueOf(e.getMessage());
                log.line("failed: " + failure);
            }
            log.line("result: " + report.summary());
            warnings = warnings(session, files, report, failure == null && !report.stopped());
            warnings.forEach(warning -> log.line("warning: " + warning.text()));
        } catch (RuntimeException e) {
            host.logger().log(Level.WARNING, "The EssentialsX import could not write its list", e);
            failure = failure == null ? String.valueOf(e.getMessage()) : failure;
        }
        if (report == null) {
            send(session, "failed", value("reason", failure));
            return;
        }
        host.logger().info("EssentialsX import" + (session.options().dryRun() ? " (dry run)" : "") + ": "
                + report.summary() + "; list in " + list);
        if (!(session.sender() instanceof ConsoleCommandSender)) {
            warnings.forEach(warning -> host.logger().warning("EssentialsX import: " + warning.text()));
        }
        if (!session.options().dryRun() && !stopping) {
            host.imported();
        }
        summary(session, report, list);
        if (report.failures() > 0) {
            send(session, "failures", number(session, "count", report.failures()));
        }
        if (failure != null) {
            send(session, "failed", value("reason", failure));
        } else if (report.stopped()) {
            send(session, "stopped", number(session, "done", report.done()), number(session, "total",
                    report.total()));
        } else if (report.failures() == 0) {
            send(session, session.options().dryRun() ? "dry-done" : "done");
        }
        warnings.forEach(warning -> send(session, warning.key(), warning.values().toArray(TagResolver[]::new)));
        if (failure == null && !report.stopped()) {
            send(session, "keep");
        }
    }

    private List<Warning> warnings(Session session, EssentialsFiles files, ImportReport report, boolean finished) {
        List<Warning> warnings = new ArrayList<>();
        if (report.mostlyOfflineIds()) {
            warnings.add(new Warning("offline-ids", "many players have offline mode ids, their homes only show up if "
                    + "the network uses the same ids", List.of()));
        }
        if (report.openWarps() > 0) {
            warnings.add(new Warning("open-warps", "warps without a permission: " + report.openWarps()
                    + ", everyone with prismarin.warps.use can use them, by default that is everyone",
                    List.of(number(session, "count", report.openWarps()))));
        }
        if (!finished) {
            return warnings;
        }
        blocked().forEach((plugin, modules) -> {
            String names = String.join(", ", modules);
            warnings.add(plugin.isEmpty()
                    ? new Warning("still-off", "switched off in config.yml: " + names, List.of(value("modules", names)))
                    : new Warning("still-left", "even without EssentialsX, " + plugin + " keeps these modules off: "
                            + names, List.of(value("plugin", plugin), value("modules", names))));
        });
        warnings.add(new Warning("losses", "balances, kits and mail are not imported, they are gone once "
                + "EssentialsX is removed; keep the folder " + files.folder() + " for a later run",
                List.of(value("folder", files.folder()))));
        return warnings;
    }

    private Runnable progress(Session session, ImportReport report, ImportLog log) {
        long[] last = {System.nanoTime()};
        return () -> {
            long now = System.nanoTime();
            if (now - last[0] >= PROGRESS_NANOS) {
                last[0] = now;
                log.flush();
                send(session, "progress", number(session, "done", report.done()), number(session, "total",
                        report.total()));
            }
        };
    }

    private void notes(Session session) {
        if (config.storageMode() == CoreConfig.StorageMode.LOCAL
                || config.storageMode() == CoreConfig.StorageMode.SQLITE) {
            send(session, "local", value("storage", config.storageMode()));
        }
        if (directory.byName(config.serverId().strip()).isEmpty()) {
            send(session, "unlisted", value("server", config.serverId().strip()));
        }
    }

    private void summary(Session session, ImportReport report, Path list) {
        send(session, "homes", number(session, "new", report.count(ImportReport.Kind.HOME, ImportStatus.CREATED)),
                number(session, "players", report.importedPlayers()),
                number(session, "there", report.count(ImportReport.Kind.HOME, ImportStatus.PRESENT)),
                number(session, "earlier", report.count(ImportReport.Kind.HOME, ImportStatus.KNOWN)),
                number(session, "skipped", report.count(ImportReport.Kind.HOME, ImportStatus.SKIPPED)));
        send(session, "warps", number(session, "new", report.count(ImportReport.Kind.WARP, ImportStatus.CREATED)),
                number(session, "there", report.count(ImportReport.Kind.WARP, ImportStatus.PRESENT)),
                number(session, "earlier", report.count(ImportReport.Kind.WARP, ImportStatus.KNOWN)),
                number(session, "skipped", report.count(ImportReport.Kind.WARP, ImportStatus.SKIPPED)));
        send(session, switch (report.spawn()) {
            case NONE -> "spawn-none";
            case CREATED -> "spawn-new";
            case PRESENT -> "spawn-there";
            case KNOWN -> "spawn-earlier";
            case MOVED -> "spawn-moved";
            case KEPT -> "spawn-kept";
            case LOBBY -> "spawn-lobby";
            case SKIPPED -> "spawn-skipped";
            case FAILED -> "spawn-failed";
        }, value("world", report.spawnWorld()));
        switch (report.defaultWorld()) {
            case SET -> send(session, "default-world", value("world", report.spawnWorld()));
            case EMPTY -> send(session, "default-world-empty", value("world", report.spawnWorld()));
            case OTHER -> send(session, "default-world-other", value("world", report.spawnWorld()));
            case FAILED -> send(session, "default-world-failed", value("world", report.spawnWorld()));
            case UNCHANGED -> {
            }
        }
        int movedHomes = report.count(ImportReport.Kind.HOME, ImportStatus.MOVED);
        int movedWarps = report.count(ImportReport.Kind.WARP, ImportStatus.MOVED);
        if (movedHomes + movedWarps > 0) {
            send(session, "moved", number(session, "homes", movedHomes), number(session, "warps", movedWarps));
        }
        if (report.count(ImportStatus.KNOWN) > 0) {
            send(session, "earlier");
        }
        names(session, "taken", report.taken());
        names(session, "adjusted", report.adjusted());
        names(session, "permission", report.permissions());
        if (report.unknownPermissions()) {
            send(session, "permission-unknown");
        }
        if (!report.unloadedWorlds().isEmpty()) {
            send(session, "unloaded", value("worlds", String.join(", ", report.unloadedWorlds())));
        }
        send(session, "list", value("file", list));
    }

    private void names(Session session, String key, ImportReport.Names names) {
        if (!names.empty()) {
            send(session, key, value("names", names.text()));
        }
    }

    private Map<String, List<String>> blocked() {
        ModuleState without = ModuleState.compute(config, compatibility,
                plugin -> !PLUGINS.contains(plugin) && host.installed(plugin));
        Map<String, List<String>> blocked = new LinkedHashMap<>();
        for (String module : CoreModules.TRAVEL) {
            if (!without.enabled(module)) {
                blocked.computeIfAbsent(without.leftTo().getOrDefault(module, ""), unused -> new ArrayList<>())
                        .add(module);
            }
        }
        return blocked;
    }

    private Predicate<Home> scope(HomeSettings settings) {
        String server = config.serverId().strip();
        Function<String, Optional<String>> groupOf = name -> directory.byName(name).map(NetworkServer::group);
        return settings.scope().partition(server, groupOf.apply(server).orElse(NetworkServer.GROUP_DEFAULT), groupOf);
    }

    private void send(Session session, String key, TagResolver... values) {
        session.sender().sendMessage(locale.render(KEY + key, session.language(), values));
    }

    private static TagResolver value(String name, Object value) {
        return Placeholder.unparsed(name, String.valueOf(value));
    }

    private static TagResolver number(Session session, String name, int value) {
        return value(name, Numbers.format(value, session.language()));
    }
}
