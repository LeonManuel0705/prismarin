// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.prismarin.api.admin.AuditService;
import net.prismarin.api.admin.MaintenanceService;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.queue.QueueService;
import net.prismarin.api.reward.Reward;
import net.prismarin.api.reward.Vote;
import net.prismarin.api.reward.VoteService;
import net.prismarin.api.reward.VoteSite;
import net.prismarin.api.reward.VoteStats;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.RemoteDispatcher;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ProxyRemoteTest {

    private final UUID here = UUID.randomUUID();
    private final UUID elsewhere = UUID.randomUUID();
    private final UUID waiting = UUID.randomUUID();
    private final QueueService queue = mock(QueueService.class);
    private final List<String> calls = new ArrayList<>();
    private final List<JsonObject> answers = new ArrayList<>();
    private final Set<String> claimed = new HashSet<>();
    private final List<Runnable> handedOff = new ArrayList<>();
    private final Executor handoff = handedOff::add;
    private final AuditService audit = mock(AuditService.class);
    private final MessageBus bus = new MessageBus() {
        @Override
        public void publish(String channel, String payloadJson) {
            assertEquals(NetworkCalls.BUS_ANSWERS, channel);
            answers.add(JsonParser.parseString(payloadJson).getAsJsonObject());
        }

        @Override
        public void subscribe(String channel, Consumer<NetworkMessage> handler) {
        }

        @Override
        public CompletableFuture<Boolean> claim(String key, Duration hold) {
            return CompletableFuture.completedFuture(claimed.add(key));
        }

        @Override
        public void close() {
        }

        @Override
        public String serverId() {
            return "proxy-a";
        }
    };
    private final RemoteDispatcher dispatcher = new RemoteDispatcher(audit, Optional::empty,
            mock(RemoteDispatcher.NoticeSink.class), Optional::empty, Optional::empty, Optional::empty,
            Optional::empty, () -> Optional.of(new Votes()), () -> Optional.of(queue), Optional::empty);

    @Test
    void aVoteClaimOverTheBusRunsOnlyOnTheProxyThatHoldsTheClaimer() {
        receive(claim(1, elsewhere));

        assertTrue(calls.isEmpty());
        assertTrue(answers.isEmpty());

        receive(claim(2, here));

        assertEquals(List.of("claim " + here), calls);
        assertEquals(1, answers.size());
        assertEquals(2, answers.getFirst().get("id").getAsInt());
        assertTrue(answers.getFirst().get("ok").getAsBoolean());
        assertEquals("lobby-1", answers.getFirst().get("to").getAsString());
    }

    @Test
    void aCallAboutNobodyInParticularRunsOnEveryProxy() {
        receive(NetworkCalls.request(3, NetworkCalls.Action.VOTE_SITES, new JsonObject()));
        JsonObject stats = new JsonObject();
        stats.addProperty("player", elsewhere.toString());
        receive(NetworkCalls.request(4, NetworkCalls.Action.VOTE_STATS, stats));

        assertEquals(List.of("sites", "stats " + elsewhere), calls);
        assertEquals(2, answers.size());
    }

    @Test
    void aQueueLeaveOrPositionsCallAlsoRunsOnTheProxyThatStillKeepsHisPlace() {
        when(queue.leave(waiting)).thenReturn(CompletableFuture.completedFuture(true));
        when(queue.positions(waiting)).thenReturn(CompletableFuture.completedFuture(List.of()));

        receive(queueCall(5, NetworkCalls.Action.QUEUE_LEAVE, waiting));
        receive(queueCall(6, NetworkCalls.Action.QUEUE_POSITIONS, waiting));
        receive(queueCall(7, NetworkCalls.Action.QUEUE_JOIN, waiting));
        receive(queueCall(8, NetworkCalls.Action.QUEUE_LEAVE, elsewhere));

        verify(queue).leave(waiting);
        verify(queue).positions(waiting);
        verify(queue, never()).join(any(), any());
        verify(queue, never()).leave(elsewhere);
        assertEquals(List.of(5, 6), answers.stream().map(answer -> answer.get("id").getAsInt()).toList());
        assertTrue(answers.getFirst().getAsJsonObject("body").get("left").getAsBoolean());
    }

    @Test
    void aMalformedRequestIsIgnored() {
        ProxyRemote.busRequest(new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-1", 0L, "[1,2"),
                Set.of(here)::contains, Set.of(waiting)::contains, dispatcher, bus, handoff, NOPLogger.NOP_LOGGER);

        assertTrue(calls.isEmpty());
        assertTrue(answers.isEmpty());
    }

    @Test
    void aVoteCastOverTheBusIsCountedOnceOnTheVotersProxy() {
        JsonObject request = vote(9, here);

        receiveOn(Set.of(elsewhere)::contains, request);
        receiveOn(Set.of(here)::contains, request);
        drain();

        assertEquals(List.of("vote " + here), calls);
        assertEquals(1, answers.size());
        assertTrue(answers.getFirst().get("ok").getAsBoolean());
    }

    @Test
    void aVoteCastForAPlayerOnNoProxyIsStillCountedExactlyOnce() {
        JsonObject request = vote(10, waiting);

        receiveOn(Set.of(here)::contains, request);
        receiveOn(Set.of(elsewhere)::contains, request);

        assertTrue(calls.isEmpty());

        drain();

        assertEquals(List.of("vote " + waiting), calls);
        assertEquals(1, answers.size());
    }

    @Test
    void aCallThatWritesSharedDataAboutNobodyRunsOnOneProxyOnly() {
        JsonObject entry = new JsonObject();
        entry.addProperty("actor", "Leon");
        entry.addProperty("action", "kick");
        when(audit.record("Leon", "kick", "", "")).thenReturn(CompletableFuture.completedFuture(null));
        JsonObject request = NetworkCalls.request(11, NetworkCalls.Action.AUDIT_RECORD, entry);

        receiveOn(Set.of(here)::contains, request);
        receiveOn(Set.of(elsewhere)::contains, request);
        drain();

        verify(audit, times(1)).record("Leon", "kick", "", "");
        assertEquals(1, answers.size());
    }

    @Test
    void aRequestWithTheSameIdFromAnotherServerStillRuns() {
        when(audit.record("Leon", "kick", "", "")).thenReturn(CompletableFuture.completedFuture(null));
        JsonObject entry = new JsonObject();
        entry.addProperty("actor", "Leon");
        entry.addProperty("action", "kick");
        JsonObject request = NetworkCalls.request(12, NetworkCalls.Action.AUDIT_RECORD, entry);

        ProxyRemote.busRequest(new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-1", 0L, request.toString()),
                Set.of(here)::contains, Set.of()::contains, dispatcher, bus, handoff, NOPLogger.NOP_LOGGER);
        ProxyRemote.busRequest(new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-2", 0L, request.toString()),
                Set.of(here)::contains, Set.of()::contains, dispatcher, bus, handoff, NOPLogger.NOP_LOGGER);

        verify(audit, times(2)).record("Leon", "kick", "", "");
    }

    @Test
    void aClaimThatFailsStillRunsOnTheProxyOfItsPlayer() {
        MessageBus broken = broken(false);

        ProxyRemote.busRequest(message(vote(13, here)), Set.of(here)::contains, Set.of()::contains, dispatcher,
                broken, handoff, NOPLogger.NOP_LOGGER);
        ProxyRemote.busRequest(message(vote(13, here)), Set.of(elsewhere)::contains, Set.of()::contains, dispatcher,
                broken, handoff, NOPLogger.NOP_LOGGER);
        drain();

        assertEquals(List.of("vote " + here), calls);
        assertEquals(1, answers.size());
    }

    @Test
    void aClaimThatThrowsStillRunsOnTheProxyOfItsPlayer() {
        ProxyRemote.busRequest(message(vote(14, here)), Set.of(here)::contains, Set.of()::contains, dispatcher,
                broken(true), handoff, NOPLogger.NOP_LOGGER);
        drain();

        assertEquals(List.of("vote " + here), calls);
    }

    @Test
    void aClaimThatFailsOnceOnTheProxyOfItsPlayerLetsAnotherProxyThatTookItRunItAlone() {
        MessageBus flaky = flaky();

        ProxyRemote.busRequest(message(vote(18, here)), Set.of(here)::contains, Set.of()::contains, dispatcher,
                flaky, handoff, NOPLogger.NOP_LOGGER);
        ProxyRemote.busRequest(message(vote(18, here)), Set.of(elsewhere)::contains, Set.of()::contains, dispatcher,
                bus, handoff, NOPLogger.NOP_LOGGER);
        drain();

        assertEquals(List.of("vote " + here), calls);
        assertEquals(1, answers.size());
    }

    @Test
    void aClaimThatFailsOnceOnTheProxyOfItsPlayerRunsThereWhenNoOtherProxyTookIt() {
        ProxyRemote.busRequest(message(vote(19, here)), Set.of(here)::contains, Set.of()::contains, dispatcher,
                flaky(), handoff, NOPLogger.NOP_LOGGER);
        drain();

        assertEquals(List.of("vote " + here), calls);
    }

    private void drain() {
        while (!handedOff.isEmpty()) {
            handedOff.remove(0).run();
        }
    }

    private MessageBus flaky() {
        return new MessageBus() {
            private boolean failed;

            @Override
            public void publish(String channel, String payloadJson) {
                answers.add(JsonParser.parseString(payloadJson).getAsJsonObject());
            }

            @Override
            public CompletableFuture<Boolean> claim(String key, Duration hold) {
                if (!failed) {
                    failed = true;
                    return CompletableFuture.failedFuture(new IllegalStateException("redis is failing over"));
                }
                return CompletableFuture.completedFuture(claimed.add(key));
            }

            @Override
            public void subscribe(String channel, Consumer<NetworkMessage> handler) {
            }

            @Override
            public void close() {
            }

            @Override
            public String serverId() {
                return "proxy-c";
            }
        };
    }

    @Test
    void aClaimThatFailsForAPlayerOnNoProxyRunsNothing() {
        MessageBus broken = broken(false);

        ProxyRemote.busRequest(message(vote(15, waiting)), Set.of(here)::contains, Set.of()::contains, dispatcher,
                broken, handoff, NOPLogger.NOP_LOGGER);
        drain();

        assertTrue(calls.isEmpty());
        assertTrue(answers.isEmpty());
    }

    @Test
    void anAuditEntryWhoseClaimFailsIsStillRecorded() {
        when(audit.record("Leon", "kick", "", "")).thenReturn(CompletableFuture.completedFuture(null));
        JsonObject entry = new JsonObject();
        entry.addProperty("actor", "Leon");
        entry.addProperty("action", "kick");
        JsonObject request = NetworkCalls.request(16, NetworkCalls.Action.AUDIT_RECORD, entry);

        ProxyRemote.busRequest(message(request), Set.of(here)::contains, Set.of()::contains, dispatcher,
                broken(false), handoff, NOPLogger.NOP_LOGGER);

        verify(audit, times(1)).record("Leon", "kick", "", "");
        assertEquals(1, answers.size());
    }

    @Test
    void aReportCallWhoseClaimFailsRunsNowhere() {
        JsonObject close = new JsonObject();
        close.addProperty("id", "r-1");
        close.addProperty("staff", "Leon");

        ProxyRemote.busRequest(message(NetworkCalls.request(17, NetworkCalls.Action.REPORT_CLOSE, close)),
                Set.of(here)::contains, Set.of()::contains, dispatcher, broken(false), handoff,
                NOPLogger.NOP_LOGGER);

        assertTrue(answers.isEmpty());
    }

    private MessageBus broken(boolean throwing) {
        return new MessageBus() {
            @Override
            public void publish(String channel, String payloadJson) {
                answers.add(JsonParser.parseString(payloadJson).getAsJsonObject());
            }

            @Override
            public CompletableFuture<Boolean> claim(String key, Duration hold) {
                if (throwing) {
                    throw new IllegalStateException("redis is read only");
                }
                return CompletableFuture.failedFuture(new IllegalStateException("redis is out of memory"));
            }

            @Override
            public void subscribe(String channel, Consumer<NetworkMessage> handler) {
            }

            @Override
            public void close() {
            }

            @Override
            public String serverId() {
                return "proxy-b";
            }
        };
    }

    private static JsonObject close(int id) {
        JsonObject body = new JsonObject();
        body.addProperty("kind", "server");
        body.addProperty("name", "bw-1");
        body.addProperty("active", true);
        body.addProperty("actor", "BedwarsReset");
        return NetworkCalls.request(id, NetworkCalls.Action.MAINTENANCE_SET, body);
    }

    private RemoteDispatcher switching(String proxy) {
        MaintenanceService maintenance = mock(MaintenanceService.class);
        when(maintenance.setServer("bw-1", true, "BedwarsReset")).thenAnswer(call -> {
            calls.add(proxy);
            return CompletableFuture.completedFuture(true);
        });
        when(maintenance.cancel(MaintenanceTarget.server("bw-1"), "BedwarsReset")).thenAnswer(call -> {
            calls.add("cancel " + proxy);
            return CompletableFuture.completedFuture(true);
        });
        return new RemoteDispatcher(audit, () -> Optional.of(maintenance), mock(RemoteDispatcher.NoticeSink.class),
                Optional::empty, Optional::empty, Optional::empty, Optional::empty, Optional::empty, Optional::empty,
                Optional::empty);
    }

    private void maintenance(String proxy, MessageBus on, Predicate<NetworkCalls.Request> shared) {
        ProxyRemote.busRequest(message(close(20)), Set.of()::contains, Set.of()::contains, switching(proxy), on,
                handoff, NOPLogger.NOP_LOGGER, shared, action -> false);
    }

    @Test
    void aMaintenanceSwitchRunsOnceWhenTheProxiesShareTheirStorage() {
        maintenance("a", bus, request -> true);
        maintenance("b", bus, request -> true);
        drain();

        assertEquals(List.of("a"), calls);
        assertEquals(1, answers.size());
    }

    @Test
    void aPlannedMaintenanceRunsOnceToo() {
        JsonObject body = new JsonObject();
        body.addProperty("change", "cancel");
        body.addProperty("kind", "server");
        body.addProperty("name", "bw-1");
        body.addProperty("actor", "BedwarsReset");
        JsonObject request = NetworkCalls.request(21, NetworkCalls.Action.MAINTENANCE_PLAN, body);
        for (String proxy : List.of("a", "b")) {
            ProxyRemote.busRequest(message(request), Set.of()::contains, Set.of()::contains, switching(proxy), bus,
                    handoff, NOPLogger.NOP_LOGGER, shared -> true, action -> false);
        }
        drain();

        assertEquals(List.of("cancel a"), calls);
        assertEquals(1, answers.size());
        assertTrue(answers.getFirst().getAsJsonObject("body").get("changed").getAsBoolean());
    }

    @Test
    void aMaintenanceSwitchRunsOnEveryProxyWithItsOwnStorage() {
        maintenance("a", bus, null);
        maintenance("b", bus, null);

        assertEquals(List.of("a", "b"), calls);
        assertEquals(2, answers.size());
    }

    @Test
    void aProxyWithoutTheModuleLeavesTheMaintenanceSwitchToTheOthers() {
        maintenance("without", bus, request -> false);
        turn();
        turn();
        turn();
        assertEquals(List.of(), calls);
        maintenance("with", bus, request -> true);
        drain();

        assertEquals(List.of("with"), calls);
    }

    private void withoutModules(JsonObject request, boolean sharedStorage) {
        ProxyRemote.busRequest(message(request), Set.of()::contains, Set.of()::contains, dispatcher, bus, handoff,
                NOPLogger.NOP_LOGGER, sharedStorage ? shared -> false : null,
                ProxyRemote.withoutMaintenance(sharedStorage));
    }

    @Test
    void aProxyWithoutTheModulesLeavesTheMaintenanceToTheOthers() {
        for (NetworkCalls.Action action : List.of(NetworkCalls.Action.MAINTENANCE_LIST,
                NetworkCalls.Action.MAINTENANCE_STATE)) {
            withoutModules(NetworkCalls.request(22, action, new JsonObject()), true);
            withoutModules(NetworkCalls.request(22, action, new JsonObject()), false);
        }
        withoutModules(close(23), false);
        withoutModules(NetworkCalls.request(24, NetworkCalls.Action.MAINTENANCE_PLAN, new JsonObject()), false);
        drain();
        assertEquals(List.of(), answers);

        withoutModules(NetworkCalls.request(25, NetworkCalls.Action.VOTE_SITES, new JsonObject()), false);
        assertEquals(1, answers.size());
        withoutModules(close(26), true);
        assertEquals(1, answers.size());
        drain();
        assertEquals(2, answers.size());
    }

    @Test
    void withoutAnyProxyThatHasTheModuleTheSwitchIsAnsweredAfterTwoSeconds() {
        maintenance("without", bus, request -> false);
        for (int turn = 1; turn < ProxyRemote.TURNS_WITHOUT_MODULE; turn++) {
            turn();
        }
        assertEquals(List.of(), answers);
        turn();

        assertEquals(1, answers.size());
        assertEquals(2_000L, ProxyRemote.HANDOFF_MILLIS * ProxyRemote.TURNS_WITHOUT_MODULE);
    }

    private void turn() {
        List<Runnable> due = List.copyOf(handedOff);
        handedOff.clear();
        due.forEach(Runnable::run);
    }

    @Test
    void aMaintenanceSwitchWhoseClaimFailsStillHappens() {
        maintenance("without", broken(false), request -> false);
        maintenance("with", broken(false), request -> true);
        drain();

        assertEquals(List.of("with"), calls);
    }

    private static NetworkMessage message(JsonObject request) {
        return new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-1", 0L, request.toString());
    }

    private void receive(JsonObject request) {
        ProxyRemote.busRequest(new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-1", 0L, request.toString()),
                Set.of(here)::contains, Set.of(waiting)::contains, dispatcher, bus, handoff, NOPLogger.NOP_LOGGER);
    }

    private void receiveOn(Predicate<UUID> connected, JsonObject request) {
        ProxyRemote.busRequest(new NetworkMessage("m", NetworkCalls.BUS_REQUESTS, "lobby-1", 0L, request.toString()),
                connected, Set.of()::contains, dispatcher, bus, handoff, NOPLogger.NOP_LOGGER);
    }

    private static JsonObject vote(int id, UUID player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", player.toString());
        body.addProperty("service", "TopList");
        return NetworkCalls.request(id, NetworkCalls.Action.VOTE_CAST, body);
    }

    private static JsonObject queueCall(int id, NetworkCalls.Action action, UUID player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", player.toString());
        if (action == NetworkCalls.Action.QUEUE_JOIN) {
            body.addProperty("target", "server:arena");
        }
        return NetworkCalls.request(id, action, body);
    }

    private static JsonObject claim(int id, UUID player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", player.toString());
        body.addProperty("name", "Leon");
        body.addProperty("limit", 10);
        return NetworkCalls.request(id, NetworkCalls.Action.VOTE_CLAIM, body);
    }

    private final class Votes implements VoteService {

        @Override
        public CompletableFuture<List<VoteSite>> sites() {
            calls.add("sites");
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public CompletableFuture<Vote> vote(String name, String service) {
            return CompletableFuture.failedFuture(new UnsupportedOperationException());
        }

        @Override
        public CompletableFuture<Vote> vote(UUID player, String service) {
            calls.add("vote " + player);
            return CompletableFuture.completedFuture(new Vote("v", player, "Leon", service, "", 0L, 1, Reward.EMPTY));
        }

        @Override
        public CompletableFuture<VoteStats> stats(UUID player) {
            calls.add("stats " + player);
            return CompletableFuture.failedFuture(new IllegalStateException("no stats here"));
        }

        @Override
        public CompletableFuture<List<Vote>> pending(UUID player) {
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public CompletableFuture<List<Vote>> claim(UUID player, String name, int limit) {
            calls.add("claim " + player);
            return CompletableFuture.completedFuture(List.of());
        }
    }
}
