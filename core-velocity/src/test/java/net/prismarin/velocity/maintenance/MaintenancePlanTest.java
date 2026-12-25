// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import net.prismarin.velocity.maintenance.MaintenancePlan.Answer;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;
import org.junit.jupiter.api.Test;

class MaintenancePlanTest {

    private static final long NOW = TestClock.START;
    private static final long MINUTE = 60_000L;
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");

    private static Result open(MaintenanceBook book, MaintenanceTarget target, long start, long end) {
        return MaintenancePlan.open(book, new MaintenanceOrder(target, "build", "New map", start, end), "Leon", NOW);
    }

    private static MaintenanceTransition only(Result result) {
        assertEquals(1, result.transitions().size());
        return result.transitions().getFirst();
    }

    @Test
    void startsAtOnceOrLater() {
        Result now = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L);
        Result later = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, NOW + 2 * MINUTE);

        assertEquals(Answer.STARTED, now.answer());
        assertTrue(now.entry().orElseThrow().removesPlayers());
        assertEquals(Set.of("bw-1"), now.book().state().servers());
        assertEquals(Answer.SCHEDULED, later.answer());
        assertEquals(MaintenanceState.OPEN, later.book().state());
        MaintenanceTransition planned = only(later);
        assertEquals(new MaintenanceTransition(planned.id(), later.entry().orElseThrow().id(), Type.SCHEDULED,
                SERVER, "build", "New map", NOW + MINUTE, NOW + 2 * MINUTE, NOW, "Leon", false, false), planned);
        assertEquals(List.of(planned), later.book().since(0L));
    }

    private static Result repeat(MaintenanceBook book, MaintenanceTarget target, String kind, String reason,
                                 long start, long end, long now) {
        return MaintenancePlan.open(book, new MaintenanceOrder("m-1", target, kind, reason, start, end, false),
                "Reset", now);
    }

    @Test
    void theSameOrderAgainKeepsItsAnswer() {
        long start = NOW + MINUTE;
        long end = NOW + 5 * MINUTE;
        MaintenanceBook planned = repeat(MaintenanceBook.EMPTY, SERVER, "build", "Map", start, end, NOW).book();
        MaintenanceBook started = MaintenancePlan.advance(planned, "m-1", start).book();
        MaintenanceBook blocked = MaintenancePlan.block(planned, SERVER, "API", NOW).book();
        MaintenanceBook atOnce = repeat(MaintenanceBook.EMPTY, SERVER, "", "", NOW, 0L, NOW).book();

        assertEquals(Answer.SCHEDULED, repeat(planned, SERVER, "build", "Map", start, end, NOW).answer());
        assertSame(planned, repeat(planned, SERVER, "build", "Map", start, end, NOW).book());
        assertEquals(Answer.STARTED, repeat(started, SERVER, "build", "Map", start, end, start + 1L).answer());
        assertEquals(Answer.SCHEDULED, repeat(blocked, SERVER, "build", "Map", start, end, NOW).answer());
        assertEquals(Answer.STARTED, repeat(atOnce, SERVER, "", "", NOW + 15L, 0L, NOW + 15L).answer());
    }

    @Test
    void anOrderWithoutAStartIsRepeatedByAProxyWhoseClockIsBehind() {
        MaintenanceBook atOnce = repeat(MaintenanceBook.EMPTY, SERVER, "", "Map", NOW, 0L, NOW).book();
        MaintenanceBook planned = repeat(MaintenanceBook.EMPTY, SERVER, "", "Map", NOW, 0L, NOW - MINUTE).book();
        long behind = NOW - 5_000L;

        assertEquals(Answer.STARTED, repeat(atOnce, SERVER, "", "Map", behind, 0L, behind).answer());
        assertSame(atOnce, repeat(atOnce, SERVER, "", "Map", behind, 0L, behind).book());
        assertEquals(Answer.NOTHING, repeat(atOnce, SERVER, "", "Map", NOW + 1L, 0L, behind).answer());
        assertEquals(Answer.NOTHING, repeat(planned, SERVER, "", "Map", behind, 0L, behind).answer());
    }

    @Test
    void aKnownIdWithAnythingElseChangesNothing() {
        long start = NOW + MINUTE;
        long end = NOW + 5 * MINUTE;
        MaintenanceBook book = repeat(MaintenanceBook.EMPTY, SERVER, "build", "Map", start, end, NOW).book();

        for (Result result : List.of(repeat(book, GROUP, "build", "Map", start, end, NOW),
                repeat(book, SERVER, "", "Map", start, end, NOW), repeat(book, SERVER, "build", "", start, end, NOW),
                repeat(book, SERVER, "build", "Map", start + 1L, end, NOW),
                repeat(book, SERVER, "build", "Map", NOW, end, NOW),
                repeat(book, SERVER, "build", "Map", start, 0L, NOW))) {
            assertEquals(Answer.NOTHING, result.answer());
            assertFalse(result.changed());
            assertSame(book, result.book());
        }
    }

    @Test
    void aLogEntryWithoutTheIdOfItsMaintenanceIsStillRead() {
        MaintenanceBook book = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book();
        JsonObject root = JsonParser.parseString(MaintenanceCodec.encode(book, Document.NONE)).getAsJsonObject();
        assertEquals(book, MaintenanceCodec.read(root.toString()).book());
        root.getAsJsonArray("log").get(0).getAsJsonObject().remove("maintenance-id");

        Document read = MaintenanceCodec.read(root.toString());

        assertEquals(List.of(), read.problems());
        assertEquals("", read.book().log().getFirst().transition().maintenanceId());
        assertEquals("", read.book().log().getFirst().transition().event().maintenanceId());
    }

    @Test
    void aSecondOneIsRefused() {
        MaintenanceBook planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, 0L).book();
        MaintenanceBook active = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book();
        MaintenanceBook blocked = MaintenancePlan.block(MaintenanceBook.EMPTY, SERVER, "API", NOW).book();

        assertEquals(Answer.ALREADY_PLANNED, open(planned, SERVER, NOW, 0L).answer());
        assertSame(planned, open(planned, SERVER, NOW, 0L).book());
        assertEquals(Answer.ALREADY_ACTIVE, open(active, SERVER, NOW + MINUTE, 0L).answer());
        assertEquals(Answer.ALREADY_ACTIVE, open(blocked, SERVER, NOW, 0L).answer());
        assertEquals(Answer.STARTED, open(active, GROUP, NOW, 0L).answer());
    }

    @Test
    void extendMovesOnlyTheEnd() {
        MaintenanceBook book = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, NOW + 2 * MINUTE).book();

        Result extended = MaintenancePlan.extend(book, SERVER, Duration.ofMinutes(30), "Alex", NOW);

        MaintenanceEntry entry = extended.entry().orElseThrow();
        assertEquals(NOW + MINUTE, entry.startAt());
        assertEquals(NOW + 32 * MINUTE, entry.endAt());
        assertEquals(book.entry(SERVER).orElseThrow().id(), entry.id());
        assertEquals(Type.EXTENDED, only(extended).type());
        assertEquals("Alex", only(extended).actor());
        assertEquals(Answer.NOTHING,
                MaintenancePlan.extend(book, GROUP, Duration.ofMinutes(30), "Alex", NOW).answer());
        MaintenanceBook endless = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book();
        Result refused = MaintenancePlan.extend(endless, SERVER, Duration.ofMinutes(30), "Alex", NOW);
        assertEquals(Answer.NO_END, refused.answer());
        assertSame(endless, refused.book());
    }

    @Test
    void offEndsAnActiveOneAndCancelsAPlannedOne() {
        MaintenanceBook active = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book();
        MaintenanceBook planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, 0L).book();

        assertEquals(Answer.ENDED, MaintenancePlan.off(active, SERVER, "Leon", NOW).answer());
        assertEquals(Type.ENDED, only(MaintenancePlan.off(active, SERVER, "Leon", NOW)).type());
        assertEquals(Answer.CANCELLED, MaintenancePlan.off(planned, SERVER, "Leon", NOW).answer());
        assertEquals(Type.CANCELLED, only(MaintenancePlan.off(planned, SERVER, "Leon", NOW)).type());
        assertTrue(MaintenancePlan.off(active, SERVER, "Leon", NOW).book().entries().isEmpty());
        assertEquals(Answer.NOTHING, MaintenancePlan.off(active, GROUP, "Leon", NOW).answer());
    }

    @Test
    void cancelIsForPlannedOnesOnly() {
        MaintenanceBook active = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book();
        MaintenanceBook planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, 0L).book();

        assertEquals(Answer.ALREADY_ACTIVE, MaintenancePlan.cancel(active, SERVER, "Leon", NOW).answer());
        assertEquals(Answer.CANCELLED, MaintenancePlan.cancel(planned, SERVER, "Leon", NOW).answer());
        assertEquals(Answer.NOTHING, MaintenancePlan.cancel(planned, GROUP, "Leon", NOW).answer());
    }

    @Test
    void theTimerRechecksIdPhaseAndTime() {
        Result planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, NOW + 5 * MINUTE);
        String id = planned.entry().orElseThrow().id();

        assertSame(planned.book(), MaintenancePlan.advance(planned.book(), id, NOW).book());
        assertSame(planned.book(), MaintenancePlan.advance(planned.book(), "other", NOW + MINUTE).book());

        Result started = MaintenancePlan.advance(planned.book(), id, NOW + MINUTE + 3L);

        assertEquals(Answer.STARTED, started.answer());
        assertEquals(NOW + MINUTE + 3L, only(started).at());
        assertTrue(only(started).automatic());
        assertSame(started.book(), MaintenancePlan.advance(started.book(), id, NOW + MINUTE + 9L).book());

        Result ended = MaintenancePlan.advance(started.book(), id, NOW + 5 * MINUTE);

        assertEquals(Answer.ENDED, ended.answer());
        assertTrue(ended.book().entries().isEmpty());
        assertEquals(Answer.NOTHING, MaintenancePlan.advance(ended.book(), id, NOW + 5 * MINUTE).answer());
    }

    @Test
    void aMaintenanceThatPassedCompletelyOnlyEnds() {
        Result planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, NOW + 2 * MINUTE);

        Result late = MaintenancePlan.advance(planned.book(), planned.entry().orElseThrow().id(), NOW + 9 * MINUTE);

        assertEquals(Type.ENDED, only(late).type());
        assertEquals(NOW + 9 * MINUTE, only(late).at());
        assertTrue(late.book().entries().isEmpty());
    }

    @Test
    void blocksOnlyStopNewJoins() {
        Result blocked = MaintenancePlan.block(MaintenanceBook.EMPTY, SERVER, "BedwarsReset", NOW);

        assertEquals(Answer.STARTED, blocked.answer());
        assertFalse(blocked.entry().orElseThrow().removesPlayers());
        assertTrue(only(blocked).blockOnly());
        assertEquals(Set.of("bw-1"), blocked.book().state().servers());
        assertEquals(Answer.ALREADY_ACTIVE,
                MaintenancePlan.block(blocked.book(), SERVER, "BedwarsReset", NOW).answer());
        assertEquals(Answer.NO_END,
                MaintenancePlan.extend(blocked.book(), SERVER, Duration.ofHours(1), "Leon", NOW).answer());
        assertEquals(Answer.ENDED, MaintenancePlan.off(blocked.book(), SERVER, "Leon", NOW).answer());
    }

    @Test
    void aBlockAndAPlanForTheSameServerDoNotTouchEachOther() {
        MaintenanceBook planned = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, 0L).book();
        MaintenanceBook both = MaintenancePlan.block(planned, SERVER, "BedwarsReset", NOW).book();

        MaintenanceBook open = MaintenancePlan.unblock(both, SERVER, "BedwarsReset", NOW).book();

        assertEquals(planned.entries(), open.entries());
        assertEquals(MaintenanceState.OPEN, open.state());
        assertEquals(Answer.NOTHING, MaintenancePlan.unblock(open, SERVER, "BedwarsReset", NOW).answer());
    }

    @Test
    void everyNetworkSwitchIsRemembered() {
        assertTrue(open(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, NOW, 0L).book().networkDecided());
        assertTrue(MaintenancePlan.off(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, "Leon", NOW).book()
                .networkDecided());
        assertTrue(MaintenancePlan.block(MaintenanceBook.EMPTY, MaintenanceTarget.NETWORK, "API", NOW).book()
                .networkDecided());
        assertFalse(open(MaintenanceBook.EMPTY, SERVER, NOW, 0L).book().networkDecided());
        assertFalse(MaintenancePlan.importNetwork(MaintenanceBook.EMPTY, NOW).networkDecided());
    }

    @Test
    void anActionIsClaimedOnceAlsoWhenItsProxyDiesAfterwards() {
        Result started = open(MaintenanceBook.EMPTY, SERVER, NOW, 0L);
        String id = started.entry().orElseThrow().id();

        Result claimed = MaintenancePlan.claim(started.book(), id, "stop:bw-1");
        MaintenanceBook stored = stored(claimed.book());

        assertEquals(Answer.DONE, claimed.answer());
        assertEquals(Answer.NOTHING, MaintenancePlan.claim(stored, id, "stop:bw-1").answer());
        assertEquals(Answer.DONE, MaintenancePlan.claim(stored, id, "stop:bw-2").answer());
        assertEquals(List.of(), claimed.transitions());
    }

    private static MaintenanceBook stored(MaintenanceBook book) {
        return MaintenanceCodec.read(MaintenanceCodec.encode(book, Document.NONE)).book();
    }

    @Test
    void namesAreAddedOnceAndBoundOnTheFirstJoin() {
        UUID steve = UUID.randomUUID();
        MaintenanceGrant everywhere = new MaintenanceGrant("Steve", Optional.empty(), Optional.empty());
        MaintenanceGrant server = new MaintenanceGrant("Steve", Optional.empty(), Optional.of(SERVER));
        MaintenanceBook book = MaintenancePlan.grant(MaintenanceBook.EMPTY, everywhere).book();
        assertEquals(Answer.NOTHING, MaintenancePlan.grant(book, new MaintenanceGrant("sTEVE", Optional.empty(),
                Optional.empty())).answer());
        book = MaintenancePlan.grant(book, server).book();

        MaintenanceBook bound = MaintenancePlan.seen(book, "STEVE", steve).book();

        assertTrue(bound.access().stream().allMatch(grant -> grant.player().equals(Optional.of(steve))));
        assertEquals(Answer.NOTHING, MaintenancePlan.seen(bound, "Steve", UUID.randomUUID()).answer());
        assertFalse(bound.access().getFirst().belongsTo(UUID.randomUUID(), "Steve"));
        Optional<UUID> offline = Optional.empty();
        assertEquals(1, MaintenancePlan.revoke(bound, "steve", offline, Optional.of(SERVER)).book().access().size());
        assertEquals(0, MaintenancePlan.revoke(bound, "steve", offline, Optional.empty()).book().access().size());
        assertEquals(Answer.NOTHING, MaintenancePlan.revoke(bound, "Alex", offline, Optional.empty()).answer());
    }

    @Test
    void aReusedNameBelongsToTheAccountThatIsOnline() {
        Optional<UUID> renamed = Optional.of(UUID.randomUUID());
        Optional<UUID> newcomer = Optional.of(UUID.randomUUID());
        MaintenanceBook book = MaintenancePlan.grant(MaintenanceBook.EMPTY,
                new MaintenanceGrant("Steve", renamed, Optional.empty())).book();

        assertEquals(0, MaintenancePlan.revoke(book, "Steve", newcomer, Optional.empty()).book().access().size());
        MaintenanceBook both = MaintenancePlan.grant(book, new MaintenanceGrant("Steve", newcomer, Optional.empty()))
                .book();
        assertEquals(2, both.access().size());
        assertEquals(List.of(renamed), MaintenancePlan.revoke(both, "Steve", newcomer, Optional.empty()).book()
                .access().stream().map(MaintenanceGrant::player).toList());
        MaintenanceBook seen = MaintenancePlan.seen(both, "Steve2", renamed.get()).book();

        assertEquals(List.of("Steve2", "Steve"), seen.access().stream().map(MaintenanceGrant::name).toList());
        assertEquals(List.of("Steve2"), MaintenancePlan.revoke(seen, "Steve", newcomer, Optional.empty()).book()
                .access().stream().map(MaintenanceGrant::name).toList());
        assertEquals(Answer.NOTHING, MaintenancePlan.grant(seen, new MaintenanceGrant("Old", renamed,
                Optional.empty())).answer());
    }

    @Test
    void theLogKeepsTheLastTransitionsWithDifferentIds() {
        MaintenanceBook book = MaintenanceBook.EMPTY;
        for (int round = 0; round < MaintenanceBook.LOG_LIMIT; round++) {
            book = open(book, SERVER, NOW, 0L).book();
            book = MaintenancePlan.off(book, SERVER, "Leon", NOW).book();
        }

        assertEquals(MaintenanceBook.LOG_LIMIT, book.log().size());
        assertEquals(2, book.since(book.revision() - 2L).size());
        assertNotEquals(book.log().get(0).transition().id(), book.log().get(1).transition().id());
        assertTrue(book.misses(0L));
        assertFalse(book.misses(book.revision() - MaintenanceBook.LOG_LIMIT));
    }

    @Test
    void switchesOfPluginsDoNotPushTheMaintenancesOutOfTheLog() {
        MaintenanceBook book = open(MaintenanceBook.EMPTY, GROUP, NOW, 0L).book();
        for (int round = 0; round < MaintenanceBook.LOG_LIMIT; round++) {
            book = MaintenancePlan.block(book, SERVER, "BedwarsReset", NOW).book();
            book = MaintenancePlan.unblock(book, SERVER, "BedwarsReset", NOW).book();
        }

        assertEquals(1 + MaintenanceBook.BLOCK_LOG_LIMIT, book.log().size());
        assertEquals(GROUP, book.log().getFirst().transition().target());
        assertTrue(book.misses(1L));
    }

    @Test
    void theDocumentKeepsEverything() {
        MaintenanceBook book = open(MaintenanceBook.EMPTY, SERVER, NOW + MINUTE, NOW + 2 * MINUTE).book();
        book = open(book, MaintenanceTarget.NETWORK, NOW, 0L).book();
        book = MaintenancePlan.block(book, GROUP, "API", NOW).book();
        book = MaintenancePlan.claim(book, book.entry(SERVER).orElseThrow().id(), "stop:bw-1").book();
        book = MaintenancePlan.grant(book, new MaintenanceGrant("Steve", Optional.of(UUID.randomUUID()),
                Optional.of(GROUP))).book();
        book = MaintenancePlan.grant(book, new MaintenanceGrant("Alex", Optional.empty(), Optional.empty())).book();
        book = MaintenancePlan.importTargets(book, List.of(SERVER), NOW);

        assertEquals(book, stored(book));
        assertEquals(MaintenanceBook.EMPTY, MaintenanceCodec.read(null).book());
        assertEquals(MaintenanceBook.EMPTY, stored(MaintenanceBook.EMPTY));
    }

    @Test
    void fieldsThisVersionDoesNotKnowSurviveAChange() {
        Document before = MaintenanceCodec.read("{\"version\":1,\"revision\":1,\"theme\":\"dark\",\"entries\":["
                + "{\"id\":\"x\",\"target\":\"server:bw-1\",\"active\":true,\"color\":\"red\"}],\"access\":["
                + "{\"name\":\"Steve\",\"note\":\"builder\"}]}");

        MaintenanceBook changed = MaintenancePlan.seen(MaintenancePlan.block(before.book(), GROUP, "API", NOW).book(),
                "Steve", UUID.randomUUID()).book();
        String after = MaintenanceCodec.encode(changed, before);

        assertTrue(after.contains("\"theme\":\"dark\""), after);
        assertTrue(after.contains("\"color\":\"red\""), after);
        assertTrue(after.contains("\"note\":\"builder\""), after);
        assertTrue(after.startsWith("{\"version\":1,\"revision\":3,"), after);
        assertEquals(changed, MaintenanceCodec.read(after).book());
    }

    @Test
    void aDamagedDocumentIsNeverReadAsOpen() {
        for (String json : List.of("", "{", "[]", "{}", "\"on\"", "{\"revision\":1,\"entries\":[{\"id\":\"x\"}]}")) {
            assertThrows(IllegalStateException.class, () -> MaintenanceCodec.read(json), json);
        }
    }
}
