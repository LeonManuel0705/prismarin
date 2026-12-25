// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.queue.QueueTarget;
import org.junit.jupiter.api.Test;

class PlayerCarriedCallsTest {

    private record Sent(NetworkCalls.Action action, UUID carrier, UUID avoid) {
    }

    private final UUID player = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final List<Sent> sent = new ArrayList<>();
    private final ProxyLink link = new ProxyLink() {
        @Override
        public CompletableFuture<JsonObject> call(NetworkCalls.Action action, JsonObject body, UUID avoid) {
            sent.add(new Sent(action, null, avoid));
            return CompletableFuture.completedFuture(new JsonObject());
        }

        @Override
        public CompletableFuture<JsonObject> callAs(UUID carrier, NetworkCalls.Action action, JsonObject body,
                                                    UUID avoid) {
            sent.add(new Sent(action, carrier, avoid));
            return CompletableFuture.completedFuture(new JsonObject());
        }
    };

    @Test
    void queueCallsForAPlayerTravelThroughHim() {
        QueueCalls queue = new QueueCalls(link);
        QueueTarget arena = QueueTarget.server("arena");

        queue.join(player, arena);
        queue.leave(player);
        queue.leave(player, arena);
        queue.positions(player);
        queue.queue(arena);
        queue.pause(arena, "Leon");

        assertEquals(List.of(new Sent(NetworkCalls.Action.QUEUE_JOIN, player, null),
                new Sent(NetworkCalls.Action.QUEUE_LEAVE, player, null),
                new Sent(NetworkCalls.Action.QUEUE_LEAVE, player, null),
                new Sent(NetworkCalls.Action.QUEUE_POSITIONS, player, null),
                new Sent(NetworkCalls.Action.QUEUE_LIST, null, null),
                new Sent(NetworkCalls.Action.QUEUE_MANAGE, null, null)), sent);
    }

    @Test
    void votesOfAPlayerTravelThroughHimButAClaimAvoidsHim() {
        RemoteVotes votes = new RemoteVotes(link);

        votes.stats(player);
        votes.pending(player);
        votes.claim(player, "Leon", 3);
        votes.vote(player, "site");
        votes.vote("Leon", "site");

        assertEquals(List.of(new Sent(NetworkCalls.Action.VOTE_STATS, player, null),
                new Sent(NetworkCalls.Action.VOTE_PENDING, player, null),
                new Sent(NetworkCalls.Action.VOTE_CLAIM, null, player),
                new Sent(NetworkCalls.Action.VOTE_CAST, player, null),
                new Sent(NetworkCalls.Action.VOTE_CAST, null, null)), sent);
    }

    @Test
    void clanActionsTravelThroughTheActingPlayer() {
        ClanCalls clans = new ClanCalls(link);

        clans.lookup(player);
        clans.act("leave", player, null, null, null, null);
        clans.list(0, 10);

        assertEquals(List.of(new Sent(NetworkCalls.Action.CLAN_LOOKUP, player, null),
                new Sent(NetworkCalls.Action.CLAN_ACT, player, null),
                new Sent(NetworkCalls.Action.CLAN_LIST, null, null)), sent);
    }

    @Test
    void aReportTravelsThroughTheReporterAndNeverThroughTheReportedPlayer() {
        new RemoteReports(link, new ModerationCatalog(link, Clock.systemUTC()))
                .file(player, "Leon", target, "cheating");

        assertEquals(new Sent(NetworkCalls.Action.REPORT_FILE, player, target), sent.getLast());
    }

    @Test
    void theCreatorCarriesTheCancelOfHisJoinMes() {
        JoinMeCalls joinMes = new JoinMeCalls(link);

        joinMes.cancel(null, player);
        joinMes.cancel("k3f9a2", null);

        assertEquals(List.of(new Sent(NetworkCalls.Action.JOINME_CANCEL, player, null),
                new Sent(NetworkCalls.Action.JOINME_CANCEL, null, null)), sent);
    }
}
