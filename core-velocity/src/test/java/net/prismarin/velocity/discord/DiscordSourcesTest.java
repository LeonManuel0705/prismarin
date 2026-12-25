// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.network.ProtocolVersion;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.moderation.ReportOutcome;
import net.prismarin.api.moderation.ReportSubmission;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.status.Heartbeat;
import net.prismarin.shared.status.MinecraftPinger;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.admin.AdminSettings;
import net.prismarin.velocity.admin.AlertMonitor;
import net.prismarin.velocity.admin.ChatHistory;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.ProxyReportApi;
import net.prismarin.velocity.admin.ReportFlow;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiscordSourcesTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-000000000042");
    private static final int PORT = 25_570;

    private final ManualClock clock = new ManualClock();
    private final Logs logs = new Logs();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<String> reachable = ConcurrentHashMap.newKeySet();
    private final List<String> console = new CopyOnWriteArrayList<>();
    private final ProxyServer proxy = mock(ProxyServer.class);
    private final ChatHistory history = new ChatHistory(clock, 900_000L);
    private FakeDiscord discord;
    private CoreServices services;
    private NetworkStatusService status;
    private AdminContext context;
    private DiscordService messages;

    @TempDir
    Path folder;

    static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }

    static final class Servers implements ServerDirectory {

        @Override
        public List<NetworkServer> servers() {
            return List.of(new NetworkServer("bw-1", "BedWars 1", "bw-1", PORT, "bedwars", Map.of()));
        }

        @Override
        public Optional<NetworkServer> byName(String name) {
            return servers().stream().filter(server -> server.name().equalsIgnoreCase(name)).findFirst();
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        discord = new FakeDiscord();
        ConsoleCommandSource source = mock(ConsoleCommandSource.class);
        doAnswer(call -> console.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(source).sendMessage(any(Component.class));
        when(proxy.getConsoleCommandSource()).thenReturn(source);
        when(proxy.getAllPlayers()).thenReturn(List.of());
        when(proxy.getPlayer(any(UUID.class))).thenReturn(Optional.empty());
        Path admin = folder.resolve("admin.yml");
        Files.writeString(admin, String.join("\n", "alerts:", "  discord-webhook: " + discord.url("main"),
                "  interval-seconds: 15", "  low-tps: 17.5", "reports:", "  priority-reporters: 3",
                "  chat-evidence:", "    enabled: true", "    reasons: []", "    custom-reasons: true", ""));
        Path file = folder.resolve(DiscordSettings.FILE_NAME);
        new DiscordMigration(admin, file, FakeDiscord::accepts, logs.logger()).run();

        CoreConfig config = ConfigLoader.load(folder.resolve("config.yml"), List.of())
                .withStorageMode(CoreConfig.StorageMode.LOCAL);
        services = CoreServices.start(config, folder, executor);
        status = new NetworkStatusService(new Servers(), services.messageBus(), Runnable::run, clock,
                (host, port, timeout) -> {
                    if (!reachable.contains(host)) {
                        throw new IOException("unreachable");
                    }
                    return new MinecraftPinger.Result(0, 50, "Paper 26.4.1", 1L);
                });
        PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
        VanishRegistry vanish = new VanishRegistry();
        context = new AdminContext(proxy, services, new ProxyMessages(new Keys(), Locale.ENGLISH, locales), vanish,
                new ModerationChannel(vanish, locales), null, new Servers(), status, AdminSettings.load(admin));
        messages = new DiscordService(file, FakeDiscord::accepts, new DiscordSender(clock, clock::pause,
                DiscordSender.Timeouts.DEFAULT, logs.logger()), new OnceGuard(OnceGuard.Mode.of(config),
                services.documents(), services.messageBus(), executor, clock, OnceGuard.Timeouts.DEFAULT,
                logs.logger()), server -> Optional.of("bedwars"), () -> "PRISMARIN", clock, logs.logger());
        messages.start();
    }

    @AfterEach
    void tearDown() {
        messages.close();
        services.close();
        discord.close();
        executor.shutdownNow();
    }

    private void heartbeat(double tps) {
        status.publish(new Heartbeat("bw-1", 0, 50, tps, 10D, 512L, 1_024L, 60L, "26.4.1",
                clock.instant().toEpochMilli(), null, null));
    }

    private void look(AlertMonitor monitor) {
        monitor.run();
        clock.advance(Duration.ofSeconds(30));
    }

    @Test
    void outagesArriveWithTheTextsOfVersion11AndStaffStillReadTheirs() {
        AlertMonitor monitor = new AlertMonitor(context, messages);
        reachable.add("bw-1");
        look(monitor);
        look(monitor);
        assertEquals(List.of(), console);

        reachable.clear();
        look(monitor);
        look(monitor);
        reachable.add("bw-1");
        look(monitor);
        discord.awaitRequests(2);
        messages.close();

        assertEquals(List.of("Offline: bw-1", "Online: bw-1"), discord.contents());
        assertEquals(List.of("alerts.server-down", "alerts.server-up"), console);
        discord.requests().forEach(request -> assertEquals("{\"parse\":[]}",
                request.body().get("allowed_mentions").toString()));
    }

    @Test
    void aServerThatIsDownFromTheStartIsNoNews() {
        AlertMonitor monitor = new AlertMonitor(context, messages);
        look(monitor);
        look(monitor);
        messages.close();

        assertEquals(List.of(), discord.requests());
        assertEquals(List.of(), console);
    }

    @Test
    void lowTpsArriveOnceUntilTheServerRecovers() {
        AlertMonitor monitor = new AlertMonitor(context, messages);
        reachable.add("bw-1");
        for (double tps : new double[] {20D, 12.34D, 9D, 19.9D, 17.49D}) {
            heartbeat(tps);
            look(monitor);
        }
        discord.awaitRequests(2);
        messages.close();

        assertEquals(List.of("Low TPS on bw-1: 12.3", "Low TPS on bw-1: 17.5"), discord.contents());
        assertEquals(List.of("alerts.low-tps", "alerts.low-tps"), console);
    }

    @Test
    void aBrokenDiscordFileLeavesTheStaffAlertsAlone() throws IOException {
        Files.writeString(folder.resolve(DiscordSettings.FILE_NAME), "messages: [\n");
        messages.close();
        messages = new DiscordService(folder.resolve(DiscordSettings.FILE_NAME), FakeDiscord::accepts,
                new DiscordSender(clock, clock::pause, DiscordSender.Timeouts.DEFAULT, logs.logger()), null,
                server -> Optional.empty(), () -> "PRISMARIN", clock, logs.logger());
        messages.start();
        AlertMonitor monitor = new AlertMonitor(context, messages);
        reachable.add("bw-1");
        look(monitor);
        reachable.clear();
        look(monitor);

        assertEquals(List.of("alerts.server-down"), console);
        assertEquals(1, logs.warnings().size());
        assertEquals(List.of(), discord.requests());
    }

    private Player steve() {
        Player player = mock(Player.class);
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo("bw-1",
                InetSocketAddress.createUnresolved("bw-1", PORT)));
        when(player.getUniqueId()).thenReturn(STEVE);
        when(player.getUsername()).thenReturn("Steve");
        when(player.getCurrentServer()).thenReturn(Optional.of(connection));
        when(player.getProtocolVersion()).thenReturn(ProtocolVersion.MINECRAFT_1_21_4);
        when(player.getClientBrand()).thenReturn("vanilla");
        when(player.getPing()).thenReturn(20L);
        when(player.hasPermission(anyString())).thenReturn(false);
        when(proxy.getPlayer(STEVE)).thenReturn(Optional.of(player));
        return player;
    }

    private static ReportSubmission report(ProxyReportApi api, String reporter, String text) {
        return api.file(UUID.nameUUIDFromBytes(reporter.getBytes()), reporter, STEVE, text)
                .orTimeout(10, TimeUnit.SECONDS).join();
    }

    @Test
    void newAndUrgentReportsArriveWithTheTextOfVersion11AndMergedOnesStayQuiet() {
        steve();
        history.record("bw-1", STEVE, "Steve", "gg ```ez``` @everyone");
        Instant spoken = clock.instant();
        ProxyReportApi api = new ProxyReportApi(context, new ReportFlow(context, history, messages));

        ReportSubmission first = report(api, "Alex", "flying %staff% @here");
        discord.awaitRequests(1);
        assertEquals(ReportOutcome.MERGED, report(api, "Mia", "hacking").outcome());
        FakeDiscord.await(() -> console.contains("reports.notify-merged"));
        assertEquals(ReportOutcome.DUPLICATE, report(api, "Mia", "hacking").outcome());
        assertEquals(ReportOutcome.MERGED, report(api, "Ben", "hacking reach").outcome());
        discord.awaitRequests(2);
        messages.close();

        String zero = String.valueOf(DiscordText.INVISIBLE);
        String chat = "\n```\n> " + DateTimeFormatter.ofPattern("HH:mm:ss").format(spoken.atZone(
                ZoneId.systemDefault())) + " Steve: gg '''ez''' @" + zero + "everyone\n```";
        String situation = " | 1.21.4 · vanilla · 20 ms" + chat;
        String id = first.report().id();
        assertEquals(ReportOutcome.FILED, first.outcome());
        assertEquals(List.of(
                "Report " + id + " (1x): Alex -> Steve (bw-1): flying %staff% @" + zero + "here" + situation,
                "URGENT Report " + id + " (3x): Ben -> Steve (bw-1): Hacking or cheats: reach" + situation),
                discord.contents());
        assertTrue(console.contains("reports.urgent"));
        assertFalse(logs.leaked());
    }

    @Test
    void anUnreachableDiscordHoldsUpNoReport() {
        steve();
        discord.hang();
        ProxyReportApi api = new ProxyReportApi(context, new ReportFlow(context, history, messages));

        assertEquals(ReportOutcome.FILED, report(api, "Alex", "hacking").outcome());
        discord.awaitRequests(1);
        assertEquals(ReportOutcome.MERGED, report(api, "Mia", "hacking").outcome());
        assertEquals(ReportOutcome.MERGED, report(api, "Ben", "hacking").outcome());
        FakeDiscord.await(() -> console.contains("reports.urgent"));

        assertEquals(1, discord.requests().size());
    }
}
