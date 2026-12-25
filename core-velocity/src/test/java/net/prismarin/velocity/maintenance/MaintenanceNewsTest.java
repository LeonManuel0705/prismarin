// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.ServerConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenancePhase;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceSchedule;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.network.MaintenanceWire;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ModerationChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceNewsTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus storageBus = new LocalMessageBus("proxies");
    private final LocalMessageBus redis = new LocalMessageBus("redis");
    private final List<MaintenancePhaseEvent> onBackend = new ArrayList<>();
    private final List<JsonObject> carried = new ArrayList<>();
    private final MaintenanceMirror mirror = mirror(true);
    private JsonFileDocumentStore shared;

    @BeforeEach
    void setUp() {
        shared = new JsonFileDocumentStore(folder.resolve("data"));
    }

    private MaintenanceMirror mirror(boolean repeated) {
        SimpleEventBus events = new SimpleEventBus();
        events.subscribe(MaintenancePhaseEvent.class, onBackend::add);
        return new MaintenanceMirror(events::publish, repeated, clock);
    }

    private TestProxy proxy(String name, boolean overRedis) {
        TestProxy proxy = new TestProxy(folder.resolve(name), new TestDocuments(shared), storageBus, clock);
        proxy.backends = overRedis ? redis : null;
        return proxy;
    }

    private List<String> heardOnBackend() {
        return onBackend.stream().map(event -> event.phase().id() + " " + event.target().id()).toList();
    }

    private void carry(TestProxy proxy, String server) {
        when(proxy.servers.get(server).sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class)))
                .thenAnswer(call -> carried.add(json(call.getArgument(1))));
    }

    private static JsonObject json(byte[] data) {
        return JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static List<String> targets(MaintenanceOverview overview) {
        return overview.windows().stream().map(window -> window.target().id()
                + (window.active() ? " active" : " planned")).sorted().toList();
    }

    @Test
    void everyPhaseReachesEachProxyOnceWithTheSameId() {
        TestProxy first = proxy("a", true).start();
        TestProxy second = proxy("b", true).start();
        first.on(SERVER, Duration.ofSeconds(20), Duration.ofSeconds(60));
        TestProxy.seconds(clock, 25, first, second);
        second.module.service().extend(SERVER, Duration.ofSeconds(30), MaintenanceActor.named("Leon")).join();
        TestProxy.seconds(clock, 90, first, second);
        first.on(GROUP, Duration.ofHours(1), null);
        second.module.service().cancel(GROUP, "Leon").join();

        List<String> expected = List.of("scheduled server:bw-1", "started server:bw-1", "extended server:bw-1",
                "ended server:bw-1", "scheduled group:bedwars", "cancelled group:bedwars");
        assertEquals(expected, first.phaseIds());
        assertEquals(first.phases, second.phases);
        assertTrue(first.phases.get(1).automatic());
        assertEquals("Leon", first.phases.getFirst().actor());
    }

    @Test
    void aBackendHearsEveryPhaseOnceFromTwoProxies() {
        mirror.start(redis);
        TestProxy first = proxy("a", true).start();
        TestProxy second = proxy("b", true).start();
        first.on(SERVER, Duration.ofSeconds(20), Duration.ofSeconds(60));
        TestProxy.seconds(clock, 90, first, second);

        assertEquals(List.of("scheduled server:bw-1", "started server:bw-1", "ended server:bw-1"), heardOnBackend());
        assertEquals(first.phases.getFirst(), onBackend.getFirst());
    }

    @Test
    void whatIsLoadedAtTheStartIsNoEvent() {
        TestProxy first = proxy("a", true).start();
        first.on(SERVER, Duration.ZERO, null);
        first.on(GROUP, Duration.ofHours(1), null);
        mirror.start(redis);

        TestProxy second = proxy("b", true).start();
        TestProxy.seconds(clock, 40, first, second);

        assertEquals(List.of(), second.phaseIds());
        assertEquals(List.of(), heardOnBackend());
        assertEquals(List.of("group:bedwars planned", "server:bw-1 active"), targets(mirror.current()));
    }

    @Test
    void aBackendThatStartsAsksForTheView() {
        TestProxy proxy = proxy("a", true).start();
        proxy.module.service().open(new MaintenanceOrder(SERVER, "", "Update", clock.millis(),
                clock.millis() + 3_600_000L), MaintenanceActor.named("Leon")).join();
        TestProxy.seconds(clock, 5, proxy);

        mirror.start(redis);
        assertEquals(List.of(), targets(mirror.current()));
        TestProxy.seconds(clock, 1, proxy);

        MaintenanceWindow window = mirror.current().active(SERVER).orElseThrow();
        assertEquals("Update", window.reason());
        assertEquals(Duration.ofSeconds(3_594), window.left(clock.instant()).orElseThrow());
        assertEquals(List.of(), heardOnBackend());
    }

    @Test
    void theViewComesBackEveryThirtySecondsAndFollowsAnEnd() {
        List<String> views = new ArrayList<>();
        redis.subscribe(MaintenanceWire.CHANNEL, message -> views.add(MaintenanceWire.event(
                JsonParser.parseString(message.payloadJson()).getAsJsonObject())));
        TestProxy proxy = proxy("a", true).start();
        mirror.start(redis);
        proxy.on(SERVER, Duration.ZERO, null);
        TestProxy.seconds(clock, 1, proxy);
        views.clear();

        TestProxy.seconds(clock, 90, proxy);
        assertEquals(List.of(MaintenanceWire.VIEW, MaintenanceWire.VIEW, MaintenanceWire.VIEW), views);
        proxy.module.service().end(SERVER, "Leon").join();

        assertEquals(MaintenanceOverview.EMPTY, mirror.current());
    }

    @Test
    void anUnreadStorageIsNotSentAsAnOpenNetwork() {
        TestProxy first = proxy("a", true).start();
        first.on(SERVER, Duration.ZERO, null);
        TestProxy second = proxy("b", true);
        second.documents.down = true;
        second.start();
        mirror.start(redis);
        TestProxy.seconds(clock, 1, first);

        TestProxy.seconds(clock, 40, second);

        assertEquals(List.of("server:bw-1 active"), targets(mirror.current()));
    }

    @Test
    void withoutRedisTheNewsTravelThroughAServerWithPlayers() {
        TestProxy proxy = proxy("a", false).start();
        carry(proxy, "bw-1");
        carry(proxy, "survival");
        proxy.join("Steve", "survival");

        proxy.on(SERVER, Duration.ZERO, null);

        assertEquals(List.of(MaintenanceWire.PHASE, MaintenanceWire.VIEW),
                carried.stream().map(MaintenanceWire::event).toList());
        MaintenanceMirror backend = mirror(false);
        carried.forEach(backend::accept);
        assertEquals(List.of("started server:bw-1"), heardOnBackend());
        assertEquals(List.of("server:bw-1 active"), targets(backend.current()));
        assertEquals(List.of("server:bw-1 active"), targets(backend.current()));
    }

    @Test
    void withoutRedisTheViewIsRepeatedToServersWithPlayers() {
        TestProxy proxy = proxy("a", false).start();
        carry(proxy, "bw-1");
        carry(proxy, "survival");
        proxy.on(SERVER, Duration.ZERO, null);
        assertEquals(0, carried.size());
        proxy.join("Steve", "survival");

        TestProxy.seconds(clock, 90, proxy);

        assertEquals(List.of(MaintenanceWire.VIEW, MaintenanceWire.VIEW, MaintenanceWire.VIEW),
                carried.stream().map(MaintenanceWire::event).toList());
    }

    @Test
    void aProxyWithOneModuleSendsTheWholeSharedStateAndOnlyItsOwnPartOtherwise() {
        TestProxy first = proxy("a", true).start();
        first.on(MaintenanceTarget.NETWORK, Duration.ofHours(1), null);
        first.on(SERVER, Duration.ZERO, null);
        mirror.start(redis);
        TestProxy half = new TestProxy(folder.resolve("b"), new TestDocuments(shared), storageBus, clock,
                new MaintenanceScope(true, false));
        half.backends = redis;
        half.start();

        TestProxy.seconds(clock, 31, half);

        assertEquals(List.of("network planned", "server:bw-1 active"), targets(mirror.current()));
        assertEquals(List.of("network planned", "server:bw-1 active"), targets(answered(half)));
        assertEquals(List.of("network planned"), targets(half.module.service().overview().join()));
        assertFalse(half.module.access().closed("bw-1"));
        TestProxy alone = new TestProxy(folder.resolve("c"), new TestDocuments(shared), null, clock,
                new MaintenanceScope(true, false));
        LocalMessageBus other = new LocalMessageBus("other");
        alone.backends = other;
        alone.start();
        MaintenanceMirror local = mirror(true);
        local.start(other);
        TestProxy.seconds(clock, 1, alone);
        assertEquals(List.of("network planned"), targets(local.current()));
        assertEquals(List.of("network planned"), targets(answered(alone)));
    }

    private static MaintenanceOverview answered(TestProxy proxy) {
        return proxy.module.service().forBackends().from("lobby").overview().join();
    }

    @Test
    void withoutRedisAPlayerWhoArrivesBringsTheViewButNoEvent() {
        TestProxy proxy = proxy("a", false).start();
        proxy.on(SERVER, Duration.ZERO, null);
        TestPlayer player = proxy.join("Steve", "survival");
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.sendPluginMessage(eq(ModerationChannel.ID), any(byte[].class)))
                .thenAnswer(call -> carried.add(json(call.getArgument(1))));
        when(player.player.getCurrentServer()).thenReturn(Optional.of(connection));

        proxy.module.feed().onServerPostConnect(new ServerPostConnectEvent(player.player, null));

        assertEquals(List.of(MaintenanceWire.VIEW), carried.stream().map(MaintenanceWire::event).toList());
        MaintenanceMirror backend = mirror(false);
        carried.forEach(backend::accept);
        assertEquals(List.of(), heardOnBackend());
        assertEquals(List.of("server:bw-1 active"), targets(backend.current()));
    }

    @Test
    void aScheduleThroughTheApiRunsTheWholeFlow() {
        TestProxy proxy = proxy("a", true).start();
        TestPlayer player = proxy.join("Steve", "bw-1");
        MaintenanceSchedule schedule = MaintenanceSchedule.of(SERVER).withReason("Reset")
                .startingAt(clock.instant().plusSeconds(20)).endingAt(clock.instant().plusSeconds(60));

        assertTrue(proxy.module.service().schedule(schedule, "BedwarsReset").join());
        assertTrue(proxy.module.service().schedule(schedule, "BedwarsReset").join());
        assertEquals(1, proxy.phases.size());

        MaintenanceWindow planned = proxy.module.service().overview().join().planned(SERVER).orElseThrow();
        assertEquals(schedule.id().toString(), planned.id());
        assertEquals("Reset", planned.reason());
        TestProxy.seconds(clock, 31, proxy);
        assertEquals("lobby", player.on());
        assertTrue(proxy.module.service().extend(SERVER, clock.instant().plusSeconds(60), "BedwarsReset").join());
        assertFalse(proxy.module.service().extend(SERVER, clock.instant().plusSeconds(30), "BedwarsReset").join());
        TestProxy.seconds(clock, 59, proxy);
        assertTrue(proxy.module.access().closed("bw-1"));
        TestProxy.seconds(clock, 2, proxy);
        assertFalse(proxy.module.access().closed("bw-1"));
        assertEquals(List.of("scheduled server:bw-1", "started server:bw-1", "extended server:bw-1",
                "ended server:bw-1"), proxy.phaseIds());
        assertEquals("BedwarsReset", proxy.phases.get(2).actor());
        assertEquals("BedwarsReset", planned.actor());
        assertEquals(Set.of(planned.id()),
                proxy.phases.stream().map(MaintenancePhaseEvent::maintenanceId).collect(Collectors.toSet()));
    }

    @Test
    void aKnownIdWithAnotherContentIsAnsweredWithNo() {
        TestProxy proxy = proxy("a", true).start();
        ProxyMaintenance service = proxy.module.service();
        MaintenanceSchedule schedule = MaintenanceSchedule.of(SERVER).withReason("Reset");
        assertTrue(service.schedule(schedule, "x").join());

        assertFalse(service.schedule(schedule.withReason("Other"), "x").join());
        assertFalse(service.schedule(new MaintenanceSchedule(schedule.id(), GROUP, "", "Reset", Optional.empty(),
                Optional.empty()), "x").join());
        clock.advance(Duration.ofSeconds(5));
        assertTrue(service.schedule(schedule, "x").join());

        assertEquals(List.of("started server:bw-1"), proxy.phaseIds());
        service.end(SERVER, "x").join();
        assertTrue(service.schedule(schedule, "x").join());
        assertEquals(List.of("started server:bw-1", "ended server:bw-1", "started server:bw-1"), proxy.phaseIds());
    }

    @Test
    void whatAGameServerChangesIsAuditedWithItsName() {
        TestProxy proxy = proxy("a", true).start();
        MaintenanceService remote = proxy.module.service().forBackends().from("lobby");
        for (Supplier<CompletableFuture<Boolean>> change : List.<Supplier<CompletableFuture<Boolean>>>of(
                () -> remote.schedule(MaintenanceSchedule.of(SERVER).withReason("Reset"), "x"),
                () -> remote.end(SERVER, "x"), () -> remote.setServer("bw-1", true, "x"),
                () -> remote.setServer("bw-1", false, "x"), () -> remote.setNetwork(true, "x"))) {
            assertTrue(change.get().join());
            clock.advance(Duration.ofSeconds(1));
        }
        proxy.module.service().setGroup("bedwars", true, "x").join();

        assertEquals(List.of("off (from lobby)", "on (from lobby)", "off (from lobby): Reset",
                "on (from lobby): Reset"), details(proxy, "server:bw-1"));
        assertEquals(List.of("on (from lobby)"), details(proxy, "network"));
        assertEquals(List.of("on"), details(proxy, "group:bedwars"));
    }

    private static List<String> details(TestProxy proxy, String target) {
        return proxy.audit.latest(target, 20).join().stream().map(AuditLog.Entry::details).toList();
    }

    @Test
    void cancelOnlyTouchesAPlanAndEndOnlyWhatIsActive() {
        TestProxy proxy = proxy("a", true).start();
        ProxyMaintenance service = proxy.module.service();
        service.schedule(MaintenanceSchedule.of(SERVER), "x").join();
        service.schedule(MaintenanceSchedule.of(GROUP).startingAt(clock.instant().plusSeconds(600)), "x").join();

        assertFalse(service.cancel(SERVER, "x").join());
        assertFalse(service.end(GROUP, "x").join());
        assertFalse(service.schedule(MaintenanceSchedule.of(SERVER), "x").join());
        assertTrue(service.cancel(GROUP, "x").join());
        assertTrue(service.end(SERVER, "x").join());

        assertEquals(MaintenanceOverview.EMPTY, service.overview().join());
        assertEquals(MaintenancePhase.ENDED, proxy.phases.getLast().phase());
    }

    @Test
    void aScheduleTheProxyCannotKeepIsRefused() {
        TestProxy proxy = proxy("a", true).start();
        Instant now = clock.instant();

        assertEquals("a maintenance can be planned at most 14 days ahead", refusal(proxy,
                MaintenanceSchedule.of(SERVER).startingAt(now.plus(Duration.ofDays(15)))));
        assertEquals("the maintenance ends in the past", refusal(proxy, new MaintenanceSchedule(UUID.randomUUID(),
                SERVER, "", "", Optional.empty(), Optional.of(now.minusSeconds(1)))));
        assertEquals("'party' is no kind of maintenance in maintenance.yml", refusal(proxy,
                MaintenanceSchedule.of(SERVER).withKind("party")));
        assertEquals("the time is out of range", refusal(proxy, MaintenanceSchedule.of(SERVER)
                .endingAt(Instant.MAX)));
        assertEquals(List.of(), proxy.phaseIds());
        proxy.on(SERVER, Duration.ZERO, Duration.ofHours(1));
        assertInstanceOf(IllegalArgumentException.class, assertThrows(CompletionException.class,
                () -> proxy.module.service().extend(SERVER, Instant.MAX, "x").join()).getCause());
    }

    private static String refusal(TestProxy proxy, MaintenanceSchedule schedule) {
        return assertThrows(CompletionException.class,
                () -> proxy.module.service().schedule(schedule, "x").join()).getCause().getMessage();
    }
}
