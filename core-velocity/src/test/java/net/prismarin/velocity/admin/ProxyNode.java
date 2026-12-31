// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonParser;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.admin.ReportService;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.moderation.DocumentPunishmentService;
import net.prismarin.shared.moderation.PunishmentBus;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.server.ServerVisits;
import org.mockito.stubbing.Answer;

final class ProxyNode {

    static final String SERVER = "lobby-1";
    static final String CLOSED = "maintenance.kick";

    static final class Guest {

        final Player player = mock(Player.class);
        final List<String> heard = new CopyOnWriteArrayList<>();
        final List<String> screens = new CopyOnWriteArrayList<>();
        final List<String> backend = new CopyOnWriteArrayList<>();
    }

    private static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key.endsWith("date-format") ? "yyyy-MM-dd" : key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }

    final List<String> console = new CopyOnWriteArrayList<>();
    final List<Throwable> crashed = new CopyOnWriteArrayList<>();
    final Executor direct = task -> {
        try {
            task.run();
        } catch (RuntimeException e) {
            crashed.add(e);
        }
    };
    final VanishRegistry vanish = new VanishRegistry();
    final EventBus events = new SimpleEventBus();
    final PunishmentService punishments;
    final AuditLog audit;
    final PunishmentFlow flow;
    final AdminContext context;
    private final PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
    private final Map<UUID, Guest> guests = new ConcurrentHashMap<>();
    private final ConsoleCommandSource consoleSource = mock(ConsoleCommandSource.class);
    private final ModerationListener listener;
    volatile UnaryOperator<CompletableFuture<List<Punishment>>> reads = UnaryOperator.identity();
    volatile UnaryOperator<CompletableFuture<Optional<Punishment>>> activeReads = UnaryOperator.identity();

    ProxyNode(Path folder, DocumentStore store, MessageBus redis, Map<String, UUID> known) {
        this(folder, store, redis, known, PunishmentLimits.DEFAULT);
    }

    ProxyNode(Path folder, DocumentStore store, MessageBus redis, Map<String, UUID> known, PunishmentLimits limits) {
        ProxyServer proxy = proxy();
        punishments = new DocumentPunishmentService(store, direct, events, Clock.systemUTC());
        audit = new AuditLog(store, direct, Clock.systemUTC());
        CoreConfig config = ConfigLoader.load(folder.resolve("config.yml"), List.of())
                .withStorageMode(CoreConfig.StorageMode.MYSQL);
        Optional<PunishmentBus> bus = Optional.ofNullable(redis).map(PunishmentBus::new);
        bus.ifPresent(shared -> shared.relay(events));
        CoreServices services = mock(CoreServices.class);
        ProfileService profiles = profiles(known);
        PunishmentService read = reading();
        when(services.config()).thenReturn(config);
        when(services.documents()).thenReturn(store);
        when(services.events()).thenReturn(events);
        when(services.punishments()).thenReturn(read);
        when(services.punishmentBus()).thenReturn(bus);
        when(services.audit()).thenReturn(audit);
        when(services.reports()).thenReturn(new ReportService(store, direct, Clock.systemUTC()));
        when(services.profiles()).thenReturn(profiles);
        context = new AdminContext(proxy, services, new ProxyMessages(new Keys(), Locale.ENGLISH, locales), vanish,
                new ModerationChannel(vanish, locales, new ServerVisits(proxy::getPlayer)), null, null, null, null);
        flow = new PunishmentFlow(context, PunishmentSettings.load(folder.resolve(PunishmentSettings.FILE_NAME)),
                new AddressKeys(store), direct, limits);
        listener = new ModerationListener(context, flow);
    }

    @SuppressWarnings("unchecked")
    private PunishmentService reading() {
        Answer<Object> stored = delegatesTo(punishments);
        return mock(PunishmentService.class, call -> switch (call.getMethod().getName()) {
            case "history" -> reads.apply((CompletableFuture<List<Punishment>>) stored.answer(call));
            case "active" -> activeReads.apply((CompletableFuture<Optional<Punishment>>) stored.answer(call));
            default -> stored.answer(call);
        });
    }

    private ProxyServer proxy() {
        ProxyServer proxy = mock(ProxyServer.class);
        when(proxy.getPlayer(any(UUID.class))).thenAnswer(call ->
                Optional.ofNullable(guests.get(call.<UUID>getArgument(0))).map(guest -> guest.player));
        when(proxy.getPlayer(anyString())).thenAnswer(call -> guests.values().stream().map(guest -> guest.player)
                .filter(player -> player.getUsername().equalsIgnoreCase(call.getArgument(0))).findFirst());
        when(proxy.getAllPlayers()).thenAnswer(call -> guests.values().stream().map(guest -> guest.player).toList());
        when(proxy.getConsoleCommandSource()).thenReturn(consoleSource);
        when(consoleSource.hasPermission(anyString())).thenReturn(true);
        record(consoleSource, console);
        return proxy;
    }

    private static ProfileService profiles(Map<String, UUID> known) {
        ProfileService profiles = mock(ProfileService.class);
        when(profiles.lookup(anyString())).thenAnswer(call ->
                CompletableFuture.completedFuture(Optional.ofNullable(known.get(call.<String>getArgument(0)))));
        when(profiles.find(any(UUID.class))).thenAnswer(call -> CompletableFuture.completedFuture(
                known.entrySet().stream().filter(entry -> entry.getValue().equals(call.getArgument(0))).findFirst()
                        .map(entry -> PlayerProfile.create(entry.getValue(), entry.getKey(), "en"))));
        return profiles;
    }

    private static void record(CommandSource source, List<String> lines) {
        doAnswer(call -> lines.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(source).sendMessage(any(Component.class));
    }

    Guest join(UUID uuid, String name, String address, String... permissions) {
        Guest guest = new Guest();
        Set<String> granted = Set.of(permissions);
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(SERVER, new InetSocketAddress("127.0.0.1", 1)));
        when(connection.sendPluginMessage(any(ChannelIdentifier.class), any(byte[].class))).thenAnswer(call ->
                guest.backend.add(JsonParser.parseString(new String(call.<byte[]>getArgument(1),
                        StandardCharsets.UTF_8)).getAsJsonObject().get("type").getAsString()));
        when(guest.player.getUniqueId()).thenReturn(uuid);
        when(guest.player.getUsername()).thenReturn(name);
        when(guest.player.getRemoteAddress()).thenReturn(new InetSocketAddress(address, 50_000));
        when(guest.player.getCurrentServer()).thenReturn(Optional.of(connection));
        when(guest.player.hasPermission(anyString())).thenAnswer(call -> granted.contains(call.getArgument(0)));
        when(guest.player.isActive()).thenAnswer(call -> guests.get(uuid) == guest);
        record(guest.player, guest.heard);
        doAnswer(call -> {
            guest.screens.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0)));
            return guests.remove(uuid, guest);
        }).when(guest.player).disconnect(any(Component.class));
        guests.put(uuid, guest);
        return guest;
    }

    void switches(Guest guest) {
        RegisteredServer previous = mock(RegisteredServer.class);
        when(previous.getServerInfo()).thenReturn(new ServerInfo("bw-1", new InetSocketAddress("127.0.0.1", 2)));
        connected(new ServerPostConnectEvent(guest.player, previous));
    }

    void arrives(Guest guest) {
        connected(new ServerPostConnectEvent(guest.player, null));
    }

    void reloads(Guest guest) {
        ServerConnection connection = guest.player.getCurrentServer().orElseThrow();
        when(connection.getPlayer()).thenReturn(guest.player);
        context.channel().onPluginMessage(new PluginMessageEvent(connection, guest.player, ModerationChannel.ID,
                ("{\"type\":\"reloaded\",\"uuid\":\"" + guest.player.getUniqueId() + "\"}")
                        .getBytes(StandardCharsets.UTF_8)));
    }

    private void connected(ServerPostConnectEvent event) {
        context.channel().visits().onPostConnect(event);
        listener.onServerConnected(event);
    }

    Optional<String> login(Guest guest) {
        return login(guest, listener::onLogin);
    }

    Optional<String> loginWhileClosed(Guest guest) {
        return login(guest, event -> {
            event.setResult(ResultedEvent.ComponentResult.denied(Component.text(CLOSED)));
            return listener.onLogin(event);
        });
    }

    Optional<String> login(Guest guest, Function<LoginEvent, EventTask> handler) {
        LoginEvent event = new LoginEvent(guest.player);
        CompletableFuture<Void> done = new CompletableFuture<>();
        handler.apply(event).execute(new Continuation() {
            @Override
            public void resume() {
                done.complete(null);
            }

            @Override
            public void resumeWithException(Throwable error) {
                done.completeExceptionally(error);
            }
        });
        done.orTimeout(10, TimeUnit.SECONDS).join();
        return event.getResult().getReasonComponent().map(PlainTextComponentSerializer.plainText()::serialize);
    }

    void answersMenus(Guest staff) {
        locales.update(staff.player.getUniqueId(), "en", SERVER);
    }

    void run(CommandSource source, String line) {
        String[] parts = line.split(" ");
        SimpleCommand command = PunishmentCommands.all(context, flow).entrySet().stream()
                .filter(entry -> entry.getKey().contains(parts[0])).findFirst().orElseThrow().getValue();
        SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
        when(invocation.source()).thenReturn(source);
        when(invocation.arguments()).thenReturn(List.of(parts).subList(1, parts.length).toArray(String[]::new));
        command.execute(invocation);
    }

    void console(String line) {
        run(consoleSource, line);
    }
}
