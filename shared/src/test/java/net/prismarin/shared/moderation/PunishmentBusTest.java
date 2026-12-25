// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentRequest;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentBusTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private final LocalMessageBus redis = new LocalMessageBus("proxy");
    private final PunishmentBus sender = new PunishmentBus(redis);
    private final PunishmentBus receiver = new PunishmentBus(redis);
    private final PunishmentBus third = new PunishmentBus(redis);

    @TempDir
    Path directory;

    private static List<String> heardBy(PunishmentBus bus) {
        List<String> heard = new ArrayList<>();
        bus.listen((op, payload) -> heard.add(op + " " + payload.get(PunishmentBus.PUNISHMENT).getAsString()));
        return heard;
    }

    private static JsonObject about(String punishment) {
        JsonObject payload = new JsonObject();
        payload.addProperty(PunishmentBus.PUNISHMENT, punishment);
        return payload;
    }

    @Test
    void onlyASharedStorageIsWorthTellingOtherProxiesAbout() {
        assertTrue(PunishmentBus.sharedStorage(CoreConfig.StorageMode.MYSQL));
        assertTrue(PunishmentBus.sharedStorage(CoreConfig.StorageMode.MONGO));
        assertFalse(PunishmentBus.sharedStorage(CoreConfig.StorageMode.LOCAL));
        assertFalse(PunishmentBus.sharedStorage(CoreConfig.StorageMode.SQLITE));
    }

    private boolean wanted(CoreConfig.StorageMode mode, boolean redisEnabled) throws IOException {
        Path file = Files.writeString(directory.resolve("config-" + redisEnabled + ".yml"),
                "redis:\n  enabled: " + redisEnabled + "\n");
        return PunishmentBus.wanted(ConfigLoader.load(file, List.of()).withStorageMode(mode));
    }

    @Test
    void proxiesOnlyTalkWithRedisAndASharedStorage() throws IOException {
        assertTrue(wanted(CoreConfig.StorageMode.MYSQL, true));
        assertTrue(wanted(CoreConfig.StorageMode.MONGO, true));
        assertFalse(wanted(CoreConfig.StorageMode.LOCAL, true));
        assertFalse(wanted(CoreConfig.StorageMode.SQLITE, true));
        assertFalse(wanted(CoreConfig.StorageMode.MYSQL, false));
        assertFalse(wanted(CoreConfig.StorageMode.MONGO, false));
    }

    @Test
    void issuedAndLiftedPunishmentsReachEveryOtherProxyWithTheirIdOnly() {
        EventBus events = new SimpleEventBus();
        sender.relay(events);
        List<String> own = heardBy(sender);
        List<String> heard = heardBy(receiver);
        List<JsonObject> raw = new ArrayList<>();
        redis.subscribe(PunishmentBus.CHANNEL, message ->
                raw.add(JsonParser.parseString(message.payloadJson()).getAsJsonObject()));
        DocumentPunishmentService service = new DocumentPunishmentService(new JsonFileDocumentStore(directory),
                Runnable::run, events, Clock.systemUTC());

        Punishment ban = service.punish(PunishmentRequest.of(STEVE, "Steve", PunishmentType.BAN, "bot", "Mod", null)
                .withAddress("hash")).join();
        service.revoke(STEVE, PunishmentType.BAN, "Mod").join();

        assertEquals(List.of("issued " + ban.id(), "lifted " + ban.id()), heard);
        assertEquals(List.of(), own);
        raw.forEach(message -> {
            message.remove("origin");
            message.remove("op");
        });
        JsonObject expected = about(ban.id());
        expected.addProperty(PunishmentBus.PLAYER, STEVE.toString());
        expected.addProperty(PunishmentBus.TYPE, "BAN");
        expected.addProperty(PunishmentBus.ADDRESS, true);
        assertEquals(List.of(expected, expected), raw);
    }

    @Test
    void anAnswerOnlyReachesTheProxyThatAsked() {
        List<String> asking = heardBy(sender);
        List<String> other = heardBy(third);
        receiver.listen((op, question) -> {
            if (op.equals("look")) {
                receiver.answer("seen", question, about("b"));
            }
        });

        sender.send("look", about("a"));

        assertEquals(List.of("seen b"), asking);
        assertEquals(List.of("look a"), other);
    }

    @Test
    void whatIsNoObjectNeverReachesTheReceiverOrTheBus() {
        List<String> heard = new ArrayList<>();
        Consumer<NetworkMessage> handler = handlerOf((op, payload) -> heard.add(op));

        for (String payload : List.of("", "[1,2", "[]", "\"issued\"", "null")) {
            assertDoesNotThrow(() -> handler.accept(message(payload)), payload);
        }
        assertEquals(List.of(), heard);
        handler.accept(message("{\"op\":\"issued\"}"));

        assertEquals(List.of("issued"), heard);
    }

    @Test
    void aReceiverThatFailsDoesNotThrowIntoTheBus() {
        Consumer<NetworkMessage> handler = handlerOf((op, payload) -> {
            throw new IllegalArgumentException("no player");
        });

        assertDoesNotThrow(() -> handler.accept(message("{\"op\":\"issued\"}")));
    }

    private static NetworkMessage message(String payload) {
        return new NetworkMessage("1", PunishmentBus.CHANNEL, "proxy", 0L, payload);
    }

    private static Consumer<NetworkMessage> handlerOf(BiConsumer<String, JsonObject> receiver) {
        List<Consumer<NetworkMessage>> handlers = new ArrayList<>();
        new PunishmentBus(new MessageBus() {
            @Override
            public void publish(String channel, String payloadJson) {
            }

            @Override
            public void subscribe(String channel, Consumer<NetworkMessage> handler) {
                handlers.add(handler);
            }

            @Override
            public String serverId() {
                return "proxy";
            }

            @Override
            public void close() {
            }
        }).listen(receiver);
        return handlers.getFirst();
    }
}
