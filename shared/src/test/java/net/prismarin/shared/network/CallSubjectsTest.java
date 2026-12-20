package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.joinme.JoinMeRequest;
import net.prismarin.api.joinme.JoinMeSpot;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.server.GameState;
import net.prismarin.shared.joinme.JoinMeDraft;
import org.junit.jupiter.api.Test;

class CallSubjectsTest {

    private final UUID player = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final List<NetworkCalls.Request> sent = new ArrayList<>();
    private final ProxyLink link = new ProxyLink() {
        @Override
        public CompletableFuture<JsonObject> call(NetworkCalls.Action action, JsonObject body, UUID avoid) {
            JsonObject wire = JsonParser.parseString(NetworkCalls.request(sent.size() + 1, action, body).toString())
                    .getAsJsonObject();
            sent.add(NetworkCalls.parseRequest(wire).orElseThrow());
            return CompletableFuture.completedFuture(new JsonObject());
        }
    };

    @Test
    void callsTheProxyRunsOnlyForAConnectedPlayerNameHim() {
        QueueTarget arena = QueueTarget.server("arena");
        QueueCalls queue = new QueueCalls(link);
        queue.join(player, arena);
        queue.leave(player);
        queue.leave(player, arena);
        queue.positions(player);
        new RemoteVotes(link).claim(player, "Leon", 3);
        new ClanCalls(link).act("kick", player, other, null, null, null);
        JoinMeDraft draft = JoinMeDraft.of(new JoinMeSpot(player, "bedwars-2", "bedwars", "arena-1",
                GameState.WAITING), JoinMeRequest.of(player));
        JoinMeCalls joinMes = new JoinMeCalls(link);
        joinMes.check(draft);
        joinMes.create(draft);
        joinMes.preview(draft);
        joinMes.join(player, "k3f9a2");
        AnnouncementCalls announcements = new AnnouncementCalls(link);
        announcements.choice(player);
        announcements.choose(player, true);

        assertEquals(12, sent.size());
        for (NetworkCalls.Request request : sent) {
            assertEquals(Optional.of(player), NetworkCalls.subject(request), request.action().id());
        }
    }

    @Test
    void callsAnyProxyCanAnswerNameNobody() {
        RemoteVotes votes = new RemoteVotes(link);
        votes.vote(player, "site");
        votes.vote("Leon", "site");
        votes.stats(player);
        votes.pending(player);
        ClanCalls clans = new ClanCalls(link);
        clans.lookup(player);
        clans.manage("add", UUID.randomUUID(), player, null, null, "member");
        new JoinMeCalls(link).cancel(null, player);
        new JoinMeCalls(link).list(player);
        new QueueCalls(link).queue(QueueTarget.server("arena"));
        new RemoteReports(link, new ModerationCatalog(link, Clock.systemUTC())).file(player, "Leon", other, "spam");

        Map<String, Optional<UUID>> subjects = new LinkedHashMap<>();
        for (NetworkCalls.Request request : sent) {
            subjects.put(request.action().id(), NetworkCalls.subject(request));
        }
        assertEquals(List.of("vote-cast", "vote-stats", "vote-pending", "clan-lookup", "clan-manage",
                "joinme-cancel", "joinme-list", "queue-list", "report-file"), List.copyOf(subjects.keySet()));
        subjects.forEach((action, subject) -> assertEquals(Optional.empty(), subject, action));
    }

    @Test
    void aSubjectThatCannotBeReadLeavesTheCallToEveryProxy() {
        JsonObject broken = new JsonObject();
        broken.addProperty("player", "not-a-uuid");
        JsonObject numeric = new JsonObject();
        numeric.addProperty("actor", 7);
        JsonObject flatDraft = new JsonObject();
        flatDraft.addProperty("draft", player.toString());

        assertEquals(Optional.empty(), NetworkCalls.subject(new NetworkCalls.Request(1,
                NetworkCalls.Action.VOTE_CLAIM, broken)));
        assertEquals(Optional.empty(), NetworkCalls.subject(new NetworkCalls.Request(2,
                NetworkCalls.Action.CLAN_ACT, numeric)));
        assertEquals(Optional.empty(), NetworkCalls.subject(new NetworkCalls.Request(3,
                NetworkCalls.Action.JOINME_CREATE, flatDraft)));
        assertEquals(Optional.empty(), NetworkCalls.subject(new NetworkCalls.Request(4,
                NetworkCalls.Action.QUEUE_JOIN, new JsonObject())));
    }
}
