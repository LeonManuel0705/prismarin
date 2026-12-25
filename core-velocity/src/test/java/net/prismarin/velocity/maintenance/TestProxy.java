// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.mockito.Answers.RETURNS_SELF;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.scheduler.Scheduler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.prismarin.api.admin.MaintenanceChangedEvent;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerStatus;
import net.prismarin.api.server.ServerStatusService;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.velocity.compat.CommandRoutes;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.LobbyBalancer;
import org.slf4j.Logger;
import org.slf4j.helpers.MessageFormatter;

final class TestProxy {

    static final MaintenanceScope BOTH = new MaintenanceScope(true, true);
    static final List<String> SERVERS = List.of("lobby", "lobby-2", "bw-1", "bw-2", "survival");

    private record Call(CommandSource source, String alias, String[] arguments) implements SimpleCommand.Invocation {
    }

    final Clock clock;
    final Path folder;
    final TestDocuments documents;
    final MessageBus bus;
    final MaintenanceScope scope;
    final ProxyServer server = mock(ProxyServer.class);
    final Map<String, RegisteredServer> servers = new LinkedHashMap<>();
    final Map<String, TestPlayer> players = new LinkedHashMap<>();
    final List<MaintenanceTransition> transitions = new CopyOnWriteArrayList<>();
    final List<MaintenanceChangedEvent> changes = new CopyOnWriteArrayList<>();
    final List<MaintenancePhaseEvent> phases = new CopyOnWriteArrayList<>();
    final List<String> console = new ArrayList<>();
    final List<String> expected = new ArrayList<>();
    final Set<String> refusing = new HashSet<>();
    final Set<String> stranding = new HashSet<>();
    final Set<String> busy = new HashSet<>();
    final Set<String> offline = new HashSet<>();
    final Queue<Runnable> waiting = new ArrayDeque<>();
    boolean holdWork;
    boolean holdConnections;
    boolean balancing;
    MessageBus backends;
    String yaml = "timezone: UTC\n";
    Executor threads;
    final SimpleEventBus events = new SimpleEventBus();
    private final Logger logger = mock(Logger.class);
    final AuditLog audit;
    MaintenanceModule module;
    MaintenanceRunner runner;
    MaintenanceCommand command;

    TestProxy(Path folder, TestDocuments documents, MessageBus bus, Clock clock) {
        this(folder, documents, bus, clock, BOTH);
    }

    TestProxy(Path folder, TestDocuments documents, MessageBus bus, Clock clock, MaintenanceScope scope) {
        this.folder = folder;
        this.documents = documents;
        this.bus = bus;
        this.clock = clock;
        this.scope = scope;
        this.audit = new AuditLog(documents, this::execute, clock);
        for (String name : SERVERS) {
            RegisteredServer registered = mock(RegisteredServer.class);
            when(registered.getServerInfo()).thenReturn(new ServerInfo(name,
                    InetSocketAddress.createUnresolved(name, 25565)));
            when(registered.getPlayersConnected()).thenAnswer(call -> online().stream()
                    .filter(player -> player.getCurrentServer().isPresent()
                            && player.getCurrentServer().get().getServer() == registered).toList());
            servers.put(name, registered);
        }
        ConsoleCommandSource log = mock(ConsoleCommandSource.class);
        when(log.hasPermission(anyString())).thenReturn(true);
        doAnswer(call -> console.add(TestPlayer.plain(call.getArgument(0)))).when(log)
                .sendMessage(any(Component.class));
        when(server.getConsoleCommandSource()).thenReturn(log);
        when(server.getEventManager()).thenReturn(mock(EventManager.class));
        Scheduler scheduler = mock(Scheduler.class);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenAnswer(call -> {
            call.getArgument(1, Runnable.class).run();
            return mock(Scheduler.TaskBuilder.class, RETURNS_SELF);
        });
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getAllServers()).thenReturn(List.copyOf(servers.values()));
        when(server.getServer(anyString())).thenAnswer(call ->
                Optional.ofNullable(servers.get(call.getArgument(0, String.class))));
        when(server.getAllPlayers()).thenAnswer(call -> online());
        when(server.getPlayer(anyString())).thenAnswer(call -> online().stream()
                .filter(player -> player.getUsername().equalsIgnoreCase(call.getArgument(0))).findFirst());
        when(server.getPlayer(any(UUID.class))).thenAnswer(call -> online().stream()
                .filter(player -> player.getUniqueId().equals(call.getArgument(0))).findFirst());
    }

    TestProxy start() {
        settings(yaml);
        ProxyMessages messages = new ProxyMessages(new YamlLocaleService(folder, "en",
                BrandingTags.formatter(Branding.DEFAULT)), Locale.ENGLISH, new PlayerLocaleRegistry());
        ProxyConfigStore config = new ProxyConfigStore(folder.resolve("proxy.yml"));
        LobbyBalancer lobbies = new LobbyBalancer(server, directory(), config, balancing);
        events.subscribe(MaintenanceTransition.class, transitions::add);
        events.subscribe(MaintenanceChangedEvent.class, changes::add);
        events.subscribe(MaintenancePhaseEvent.class, phases::add);
        module = MaintenanceModule.create(new MaintenanceModule.Setup(folder.getFileName().toString(), server, scope,
                documents, bus, backends, events, audit, directory(), lobbies, config, messages, folder,
                this::execute, clock, logger));
        runner = module.run();
        lobbies.start(this, status());
        module.moveWith((player, name) -> expected.add(name));
        module.ready();
        command = module.command(CommandRoutes.ALL);
        return this;
    }

    private ServerStatusService status() {
        ServerStatusService status = mock(ServerStatusService.class);
        when(status.refresh()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(status.status(anyString())).thenAnswer(call -> {
            String name = call.getArgument(0);
            return Optional.of(offline.contains(name) ? ServerStatus.offline(name, clock.instant())
                    : new ServerStatus(name, true, 0, 100, 1L, "", true, 20D, 1D, 0L, 0L, 0L, clock.instant(),
                    GameState.UNKNOWN, ""));
        });
        return status;
    }

    boolean warned(String text) {
        return logged(logger, "warn", text);
    }

    long warnings(String text) {
        return lines(logger, "warn").filter(line -> line.contains(text)).count();
    }

    static boolean logged(Logger logger, String level, String text) {
        return lines(logger, level).anyMatch(line -> line.contains(text));
    }

    private static Stream<String> lines(Logger logger, String level) {
        return mockingDetails(logger).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals(level))
                .map(call -> MessageFormatter.arrayFormat(call.getArgument(0), Arrays.copyOfRange(call.getArguments(),
                        1, call.getArguments().length)).getMessage());
    }

    void settings(String yaml) {
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(MaintenanceSettings.FILE_NAME), yaml);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ServerDirectory directory() {
        List<NetworkServer> known = List.of(network("lobby", "lobby"), network("lobby-2", "lobby"),
                network("bw-1", "bedwars"), network("bw-2", "bedwars"), network("survival", "survival"));
        return new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return known;
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return known.stream().filter(server -> server.name().equalsIgnoreCase(name)).findFirst();
            }
        };
    }

    private static NetworkServer network(String name, String group) {
        return new NetworkServer(name, name, "localhost", 25565, group, Map.of());
    }

    private void execute(Runnable task) {
        if (threads != null) {
            threads.execute(task);
        } else if (holdWork) {
            waiting.add(task);
        } else {
            task.run();
        }
    }

    void work() {
        holdWork = false;
        while (!waiting.isEmpty()) {
            waiting.poll().run();
        }
    }

    private Collection<Player> online() {
        return players.values().stream().filter(player -> player.disconnected == null)
                .map(player -> player.player).toList();
    }

    TestPlayer join(String name, String on, String... permissions) {
        TestPlayer player = new TestPlayer(name, permissions);
        player.server = servers.get(on);
        players.put(name, player);
        when(player.player.createConnectionRequest(any())).thenAnswer(call -> request(player, call.getArgument(0)));
        return player;
    }

    private ConnectionRequestBuilder request(TestPlayer player, RegisteredServer target) {
        ConnectionRequestBuilder builder = mock(ConnectionRequestBuilder.class);
        when(builder.connect()).thenAnswer(call -> {
            if (holdConnections) {
                return new CompletableFuture<ConnectionRequestBuilder.Result>();
            }
            return CompletableFuture.completedFuture(result(connect(player, target)));
        });
        return builder;
    }

    private ConnectionRequestBuilder.Status connect(TestPlayer player, RegisteredServer target) {
        if (player.server == target) {
            return ConnectionRequestBuilder.Status.ALREADY_CONNECTED;
        }
        ServerPreConnectEvent event = new ServerPreConnectEvent(player.player, target, player.server);
        module.guard().onPreConnect(event);
        if (!event.getResult().isAllowed()) {
            return ConnectionRequestBuilder.Status.CONNECTION_CANCELLED;
        }
        RegisteredServer landed = event.getResult().getServer().orElseThrow();
        String name = landed.getServerInfo().getName();
        if (busy.contains(name)) {
            return ConnectionRequestBuilder.Status.CONNECTION_IN_PROGRESS;
        }
        if (stranding.contains(name)) {
            player.server = null;
            return ConnectionRequestBuilder.Status.SERVER_DISCONNECTED;
        }
        if (refusing.contains(name)) {
            return ConnectionRequestBuilder.Status.SERVER_DISCONNECTED;
        }
        player.server = landed;
        return ConnectionRequestBuilder.Status.SUCCESS;
    }

    private static ConnectionRequestBuilder.Result result(ConnectionRequestBuilder.Status status) {
        ConnectionRequestBuilder.Result result = mock(ConnectionRequestBuilder.Result.class);
        when(result.getStatus()).thenReturn(status);
        return result;
    }

    void run(TestPlayer player, String line) {
        command.execute(new Call(player == null ? server.getConsoleCommandSource() : player.player, "maintenance",
                line.isEmpty() ? new String[0] : line.split(" ", -1)));
    }

    MaintenancePlan.Result on(MaintenanceTarget target, Duration delay, Duration length) {
        long start = clock.millis() + delay.toMillis();
        return module.service().open(new MaintenanceOrder(target, "", "", start,
                length == null ? 0L : start + length.toMillis()), MaintenanceActor.named("Leon")).join();
    }

    boolean networkClosed() {
        return module.motd().isPresent();
    }

    List<String> transitionTypes() {
        return transitions.stream().map(transition -> transition.type().id() + " " + transition.target().id())
                .toList();
    }

    List<String> phaseIds() {
        return phases.stream().map(event -> event.phase().id() + " " + event.target().id()).toList();
    }

    static void seconds(TestClock clock, int seconds, TestProxy... proxies) {
        for (int second = 0; second < seconds; second++) {
            clock.advance(Duration.ofSeconds(1));
            for (TestProxy proxy : proxies) {
                proxy.module.tick(proxy.runner);
            }
        }
    }
}
