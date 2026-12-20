package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonParser;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.queue.QueuedTeleports;
import net.prismarin.shared.status.NetworkStatusService;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class QueueRetryTest {

    private static final QueueTarget GAME = QueueTarget.server("game");
    private static final long NOW = 7_000_000L;
    private static final long SENT_EXPIRY = NOW + 60_000L;

    @TempDir
    Path directory;

    private final UUID uuid = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private JsonFileDocumentStore documents;
    private QueueManager queue;

    @BeforeEach
    void setUp() {
        ProxyServer proxy = mock(ProxyServer.class);
        RegisteredServer game = mock(RegisteredServer.class);
        when(game.getServerInfo()).thenReturn(new ServerInfo("game", InetSocketAddress.createUnresolved("game",
                25566)));
        when(proxy.getServer("game")).thenReturn(Optional.of(game));
        when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn("Steve");
        ConnectionRequestBuilder.Result full = mock(ConnectionRequestBuilder.Result.class);
        when(full.getStatus()).thenReturn(ConnectionRequestBuilder.Status.SERVER_DISCONNECTED);
        ConnectionRequestBuilder request = mock(ConnectionRequestBuilder.class);
        when(request.connect()).thenReturn(CompletableFuture.completedFuture(full));
        when(player.createConnectionRequest(game)).thenReturn(request);

        ServerDirectory servers = mock(ServerDirectory.class);
        SimpleEventBus events = new SimpleEventBus();
        Clock clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);
        queue = new QueueManager(new Object(), proxy, NOPLogger.NOP_LOGGER, servers,
                new NetworkStatusService(servers, new LocalMessageBus("proxy"), Runnable::run),
                new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()), events,
                QueueSettings.standard(), directory.resolve(QueueSettings.FILE_NAME), clock);
        documents = new JsonFileDocumentStore(directory.resolve("storage"));
        new QueuedTeleportSync(documents, Runnable::run, NOPLogger.NOP_LOGGER, clock).attach(events, queue);
        documents.save(QueuedTeleports.COLLECTION, uuid.toString(), "{\"kind\":\"warp\",\"name\":\"arena\","
                + "\"target\":\"server:game\",\"cost\":25,\"currency\":\"coins\",\"expires\":" + SENT_EXPIRY + "}");
    }

    @Test
    void aSendTheServerRefusedKeepsTheWarpValidWhileThePlayerWaits() {
        QueueResult answer = queue.join(uuid, GAME).join();

        assertEquals(QueueStatus.SENT, answer.status());
        verify(player).sendMessage(Component.text("queue.send-failed"));
        assertEquals(1, queue.positions(uuid).join().size());
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());
    }

    @Test
    void leavingTheQueueAfterwardsStillRemovesTheWarp() {
        queue.join(uuid, GAME).join();

        assertTrue(queue.leave(uuid).join());
        assertEquals(Optional.empty(), expires());
    }

    @Test
    void theLastFailedSendRemovesTheWarp() {
        queue.join(uuid, GAME).join();
        queue.sendNext(GAME).join();
        assertEquals(Optional.of(NOW + QueuedTeleports.QUEUED_MILLIS), expires());

        queue.sendNext(GAME).join();

        assertEquals(0, queue.positions(uuid).join().size());
        assertEquals(Optional.empty(), expires());
    }

    private Optional<Long> expires() {
        return documents.find(QueuedTeleports.COLLECTION, uuid.toString())
                .map(json -> JsonParser.parseString(json).getAsJsonObject().get(QueuedTeleports.EXPIRES).getAsLong());
    }

    private static final class Keys implements LocaleService {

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
}
