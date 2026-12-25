// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.prismarin.api.queue.QueueLeftEvent;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import org.junit.jupiter.api.Test;

class QueueBookTest {

    private static final QueueTarget BEDWARS = QueueTarget.group("bedwars");
    private static final QueueTarget SKYWARS = QueueTarget.group("skywars");
    private static final QueueTarget BW_1 = QueueTarget.server("bw-1");

    private final QueueBook book = new QueueBook();
    private final UUID anna = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();
    private final UUID cara = UUID.randomUUID();
    private final UUID dana = UUID.randomUUID();
    private final UUID emil = UUID.randomUUID();

    private static Function<QueueTarget, List<QueueBook.Slot>> slots(Map<QueueTarget, List<QueueBook.Slot>> slots) {
        return target -> slots.getOrDefault(target, List.of());
    }

    private static QueueBook.Slot slot(String server, int free) {
        return new QueueBook.Slot(server, free, 1, 0);
    }

    private List<UUID> owners(List<QueueBook.Assignment> assignments) {
        return assignments.stream().map(QueueBook.Assignment::owner).toList();
    }

    @Test
    void samePriorityKeepsFirstComeFirstServed() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        book.join(BEDWARS, cara, List.of(), 0, true, 200L);
        assertEquals(1, book.position(anna).orElseThrow().position());
        assertEquals(2, book.position(ben).orElseThrow().position());
        assertEquals(3, book.position(cara).orElseThrow().position());
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))),
                target -> true, 1_000L);
        assertEquals(List.of(anna, ben), owners(sent));
        assertEquals(1, book.position(cara).orElseThrow().position());
    }

    @Test
    void higherPriorityGoesFirstAndTiesStayInOrder() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 10, true, 200L);
        book.join(BEDWARS, cara, List.of(), 20, true, 300L);
        book.join(BEDWARS, dana, List.of(), 10, true, 400L);
        assertEquals(List.of(cara, ben, dana, anna), book.entries(BEDWARS, UUID::toString).stream()
                .map(entry -> entry.owner()).toList());
        assertEquals(4, book.position(anna).orElseThrow().position());
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 3)))),
                target -> true, 1_000L);
        assertEquals(List.of(cara, ben, dana), owners(sent));
    }

    @Test
    void partyWaitsUntilEveryoneFitsAndHoldsThePlayersBehind() {
        book.join(BEDWARS, anna, List.of(ben, cara), 0, true, 100L);
        book.join(BEDWARS, dana, List.of(), 0, true, 200L);
        QueuePosition position = book.position(ben).orElseThrow();
        assertEquals(anna, position.owner());
        assertEquals(3, position.unitSize());
        assertEquals(4, position.players());
        assertTrue(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L).isEmpty());
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 3)))),
                target -> true, 2_000L);
        assertEquals(1, sent.size());
        assertEquals(List.of(anna, ben, cara), sent.getFirst().players());
        assertEquals(3, book.inFlight("BW-1"));
    }

    @Test
    void withoutHoldingSmallerUnitsTakeFreeSlotsBehindAParty() {
        book.join(BEDWARS, anna, List.of(ben, cara), 0, true, 100L);
        book.join(BEDWARS, dana, List.of(), 0, true, 200L);
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))),
                target -> false, 1_000L);
        assertEquals(List.of(dana), owners(sent));
        assertEquals(1, book.position(anna).orElseThrow().position());
    }

    @Test
    void partyChoosesTheServerWhereEveryoneFits() {
        book.join(BEDWARS, anna, List.of(ben, cara), 0, true, 100L);
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(
                new QueueBook.Slot("bw-1", 2, 0, 10), new QueueBook.Slot("bw-2", 5, 1, 3)))), target -> true, 1L);
        assertEquals("bw-2", sent.getFirst().server());
    }

    @Test
    void startingServersAndFullerServersArePreferred() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(
                new QueueBook.Slot("bw-1", 4, 1, 2), new QueueBook.Slot("bw-2", 4, 1, 6),
                new QueueBook.Slot("bw-3", 1, 0, 1)))), target -> true, 1L);
        assertEquals("bw-3", sent.get(0).server());
        assertEquals("bw-2", sent.get(1).server());
    }

    @Test
    void maxPlayersAndFlightsLimitHowManyAreSent() {
        for (UUID player : List.of(anna, ben, cara, dana)) {
            book.join(BW_1, player, List.of(), 0, true, 100L);
        }
        assertEquals(2, book.plan(slots(Map.of(BW_1, List.of(slot("bw-1", 2)))), target -> true, 1L).size());
        assertTrue(book.plan(slots(Map.of(BW_1, List.of(slot("bw-1", 2)))), target -> true, 2L).isEmpty());
        book.landed(anna);
        book.landed(ben);
        assertEquals(1, book.plan(slots(Map.of(BW_1, List.of(slot("bw-1", 1)))), target -> true, 3L).size());
        assertEquals(1, book.plan(slots(Map.of(BW_1, List.of(slot("bw-1", QueueBook.Slot.UNLIMITED)))),
                target -> true, 4L).size());
        assertTrue(book.plan(slots(Map.of(BW_1, List.of())), target -> true, 5L).isEmpty());
    }

    @Test
    void queuesForTheSameServerShareItsSlotsInJoinOrder() {
        book.join(BW_1, anna, List.of(), 0, true, 300L);
        book.join(BEDWARS, ben, List.of(), 0, true, 100L);
        book.join(BEDWARS, cara, List.of(), 0, true, 400L);
        List<QueueBook.Slot> shared = List.of(slot("bw-1", 2));
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BW_1, shared, BEDWARS, shared)), target -> true, 1L);
        assertEquals(List.of(ben, anna), owners(sent));
        assertEquals(1, book.size(BEDWARS));
    }

    @Test
    void disconnectedOwnerKeepsThePlaceDuringTheGraceTime() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        assertTrue(book.offline(anna, 1_000L).isEmpty());
        assertTrue(book.away(anna));
        assertFalse(book.position(anna).orElseThrow().online());
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))),
                target -> true, 2_000L);
        assertEquals(List.of(ben), owners(sent));
        assertTrue(book.expire(30_000L, 60_000L).isEmpty());
        List<QueuePosition> back = book.online(anna);
        assertEquals(1, back.getFirst().position());
        assertTrue(back.getFirst().online());
        book.landed(ben);
        assertEquals(List.of(anna), owners(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))),
                target -> true, 31_000L)));
    }

    @Test
    void graceTimeRunsOutAndRemovesTheOwnerWithTheParty() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.offline(anna, 1_000L);
        assertTrue(book.expire(60_999L, 60_000L).isEmpty());
        List<QueueBook.Removal> removed = book.expire(61_000L, 60_000L);
        assertEquals(1, removed.size());
        assertEquals(QueueLeftEvent.Reason.DISCONNECTED, removed.getFirst().reason());
        assertEquals(List.of(ben), removed.getFirst().party());
        assertFalse(book.queued(anna));
        assertFalse(book.queued(ben));
        assertFalse(book.away(anna));
    }

    @Test
    void disconnectedMemberLeavesThePartyUnitAtOnce() {
        book.join(BEDWARS, anna, List.of(ben, cara), 0, true, 100L);
        List<QueueBook.Removal> removed = book.offline(ben, 1_000L);
        assertEquals(1, removed.size());
        assertEquals(ben, removed.getFirst().player());
        assertEquals(List.of(cara), book.position(anna).orElseThrow().party());
        assertFalse(book.away(ben));
    }

    @Test
    void pausedQueueSendsNobodyUntilItIsResumed() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        assertTrue(book.pause(BEDWARS));
        assertFalse(book.pause(BEDWARS));
        assertTrue(book.paused(BEDWARS));
        assertTrue(book.position(anna).orElseThrow().paused());
        assertTrue(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 5)))), target -> true, 1L).isEmpty());
        assertTrue(book.holds(BEDWARS));
        assertTrue(book.resume(BEDWARS));
        assertFalse(book.resume(BEDWARS));
        assertEquals(List.of(anna), owners(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 5)))),
                target -> true, 2L)));
    }

    @Test
    void emptyQueuesCanBePausedAndHoldNewConnections() {
        assertFalse(book.holds(BW_1));
        book.pause(BW_1);
        assertTrue(book.holds(BW_1));
        assertEquals(List.of(BW_1), book.targets());
        book.resume(BW_1);
        assertTrue(book.targets().isEmpty());
    }

    @Test
    void switchingServersLeavesTheQueue() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.join(SKYWARS, cara, List.of(), 0, false, 100L);
        List<QueueBook.Removal> member = book.leave(ben, null, QueueLeftEvent.Reason.SWITCHED_SERVER);
        assertEquals(List.of(ben), member.getFirst().players());
        assertTrue(book.queued(anna));
        List<QueueBook.Removal> owner = book.leave(anna, null, QueueLeftEvent.Reason.SWITCHED_SERVER);
        assertEquals(QueueLeftEvent.Reason.SWITCHED_SERVER, owner.getFirst().reason());
        assertFalse(book.queued(anna));
        assertTrue(book.queued(cara));
    }

    @Test
    void oneQueuePerPlayerMovesThePlayerToTheNewQueue() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        QueueBook.Joined joined = book.join(SKYWARS, anna, List.of(), 0, true, 200L);
        assertEquals(QueueStatus.QUEUED, joined.status());
        assertEquals(1, joined.removed().size());
        assertEquals(BEDWARS, joined.removed().getFirst().target());
        assertEquals(QueueLeftEvent.Reason.OTHER_QUEUE, joined.removed().getFirst().reason());
        assertEquals(List.of(SKYWARS), book.positions(anna).stream().map(QueuePosition::target).toList());
    }

    @Test
    void severalQueuesAreAllowedWhenConfiguredAndTheFirstSendWins() {
        book.join(BEDWARS, anna, List.of(), 0, false, 100L);
        book.join(SKYWARS, anna, List.of(), 0, false, 200L);
        assertEquals(2, book.positions(anna).size());
        List<QueueBook.Assignment> sent = book.plan(slots(Map.of(SKYWARS, List.of(slot("sw-1", 1)))),
                target -> true, 1L);
        assertEquals(SKYWARS, sent.getFirst().target());
        List<QueueBook.Removal> removed = book.landed(anna);
        assertEquals(1, removed.size());
        assertEquals(QueueLeftEvent.Reason.SENT_ELSEWHERE, removed.getFirst().reason());
        assertFalse(book.queued(anna));
    }

    @Test
    void joiningTheSameQueueTwiceKeepsThePlace() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        QueueBook.Joined again = book.join(BEDWARS, ben, List.of(), 50, true, 300L);
        assertEquals(QueueStatus.ALREADY_QUEUED, again.status());
        assertEquals(2, again.position().position());
        QueueBook.Joined member = book.join(QueueTarget.group("bedwars"), cara, List.of(), 0, true, 400L);
        assertEquals(QueueStatus.QUEUED, member.status());
    }

    @Test
    void partyJoinPullsMembersOutOfTheirOwnQueues() {
        book.join(BEDWARS, ben, List.of(), 0, true, 100L);
        book.join(SKYWARS, cara, List.of(), 0, true, 100L);
        QueueBook.Joined joined = book.join(BEDWARS, anna, List.of(ben, cara, anna), 0, true, 200L);
        assertEquals(List.of(new QueueBook.Removal(SKYWARS, cara, List.of(), QueueLeftEvent.Reason.OTHER_QUEUE)),
                joined.removed());
        assertEquals(List.of(ben, cara), book.position(anna).orElseThrow().party());
        assertEquals(1, book.size(BEDWARS));
        assertEquals(0, book.size(SKYWARS));
    }

    @Test
    void aPartyJoinTakesOverTheOwnPlaceOfAMemberForTheSameTargetWithoutReportingHimAsLeft() {
        book.join(BEDWARS, ben, List.of(), 0, true, 100L);
        book.join(BEDWARS, cara, List.of(dana), 0, false, 150L);

        QueueBook.Joined joined = book.join(BEDWARS, anna, List.of(ben, cara), 0, false, 200L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, dana, List.of(), QueueLeftEvent.Reason.PARTY_CHANGED)),
                joined.removed());
        assertEquals(List.of(anna), book.positions(ben).stream().map(QueuePosition::owner).toList());
        assertEquals(List.of(anna), book.positions(cara).stream().map(QueuePosition::owner).toList());
        assertFalse(book.queued(dana));
        assertEquals(1, book.size(BEDWARS));
    }

    @Test
    void aMemberWhoStillWaitsForTheSameTargetInAnotherUnitIsNotReportedAsLeft() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(ben), 0, true, 1_100L);
        book.join(SKYWARS, anna, List.of(), 0, true, 1_200L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(), QueueLeftEvent.Reason.OTHER_QUEUE)),
                book.retry(anna, 1_300L, 1_000L, 1_000L, true));
        assertEquals(List.of(cara), book.positions(ben).stream().map(QueuePosition::owner).toList());
    }

    @Test
    void aFailedSendUnderOneQueuePerPlayerDoesNotReportAMemberWhoWaitsForTheSameTargetElsewhere() {
        book.join(BEDWARS, dana, List.of(emil), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(emil), 0, true, 1_100L);
        book.join(SKYWARS, dana, List.of(), 0, true, 1_200L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, dana, List.of(), QueueLeftEvent.Reason.OTHER_QUEUE)),
                book.failed(dana, 1_300L, 1_000L, 3, true));
        assertEquals(List.of(cara), book.positions(emil).stream().map(QueuePosition::owner).toList());
    }

    @Test
    void aFailedSendDoesNotReportAMemberWhoWaitsForTheSameTargetElsewhere() {
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(ben), 0, false, 1_100L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(), QueueLeftEvent.Reason.FAILED)),
                book.failed(anna, 1_200L, 1_000L, 1, false));
        assertEquals(List.of(cara), book.positions(ben).stream().map(QueuePosition::owner).toList());
    }

    @Test
    void aStaleMembershipIsDroppedQuietlyWhileTheMemberWaitsForTheSameTargetElsewhere() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(ben), 0, true, 1_100L);
        assertEquals(List.of(), book.retry(anna, 1_200L, 1_000L, 1_000L, true));
        assertEquals(List.of(anna, cara), book.positions(ben).stream().map(QueuePosition::owner).toList());

        assertEquals(List.of(), book.prune((owner, member) -> !owner.equals(anna),
                QueueLeftEvent.Reason.PARTY_CHANGED));

        assertEquals(List.of(), book.position(anna).orElseThrow().party());
        assertEquals(List.of(cara), book.positions(ben).stream().map(QueuePosition::owner).toList());
    }

    @Test
    void anOwnerWhoLeavesDoesNotTakeAMemberAlongWhoWaitsForTheSameTargetElsewhere() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(ben), 0, true, 1_100L);
        book.retry(anna, 1_200L, 1_000L, 1_000L, true);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(), QueueLeftEvent.Reason.LEFT)),
                book.leave(anna, null, QueueLeftEvent.Reason.LEFT));
        assertTrue(book.queued(ben));
    }

    @Test
    void underSeveralQueuesTheMembersOfAnotherUnitOfTheLeaderLeaveWhenHeIsSentElsewhere() {
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.join(SKYWARS, anna, List.of(cara), 0, false, 200L);
        book.plan(slots(Map.of(SKYWARS, List.of(slot("sw-1", 2)))), target -> true, 1_000L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(), QueueLeftEvent.Reason.SENT_ELSEWHERE),
                new QueueBook.Removal(BEDWARS, ben, List.of(), QueueLeftEvent.Reason.PARTY_CHANGED)),
                book.landed(anna));
        assertFalse(book.queued(ben));
        assertTrue(book.empty());
    }

    @Test
    void underSeveralQueuesMembersWhoLandedWithTheLeaderLeaveHisOtherUnitWithHim() {
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.join(SKYWARS, anna, List.of(ben), 0, false, 200L);
        book.plan(slots(Map.of(SKYWARS, List.of(slot("sw-1", 2)))), target -> true, 1_000L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(ben),
                QueueLeftEvent.Reason.SENT_ELSEWHERE)), book.landed(anna));
        assertFalse(book.queued(ben));
    }

    @Test
    void partyMembersWhoLeftThePartyAreDropped() {
        book.join(BEDWARS, anna, List.of(ben, cara), 0, true, 100L);
        List<QueueBook.Removal> removed = book.prune((owner, member) -> !member.equals(cara),
                QueueLeftEvent.Reason.PARTY_CHANGED);
        assertEquals(List.of(cara), removed.stream().map(QueueBook.Removal::player).toList());
        assertEquals(List.of(ben), book.position(anna).orElseThrow().party());
    }

    @Test
    void failedSendGoesBackToTheSamePlaceAndWaits() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L);
        assertTrue(book.flightOf(anna).isPresent());
        assertEquals(List.of(), book.failed(anna, 1_000L, 5_000L, 3, true));
        assertEquals(1, book.position(anna).orElseThrow().position());
        assertEquals(List.of(ben), owners(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))),
                target -> true, 2_000L)));
        book.landed(ben);
        assertEquals(List.of(anna), owners(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))),
                target -> true, 6_000L)));
    }

    @Test
    void repeatedFailuresTakeThePlayerOutOfTheQueue() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        for (int attempt = 1; attempt < 3; attempt++) {
            book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, attempt * 10_000L);
            assertTrue(book.failed(anna, attempt * 10_000L, 1_000L, 3, true).isEmpty());
        }
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 40_000L);
        List<QueueBook.Removal> removal = book.failed(anna, 40_000L, 1_000L, 3, true);
        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(), QueueLeftEvent.Reason.FAILED)), removal);
        assertFalse(book.queued(anna));
    }

    @Test
    void heldBackSendsReturnWithoutCountingAsFailure() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L);
        assertEquals(List.of(), book.retry(anna, 1_000L, 5_000L, 0L, true));
        assertTrue(book.queued(anna));
        assertTrue(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 2_000L).isEmpty());
        List<QueueBook.Assignment> again = book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))),
                target -> true, 6_000L);
        assertEquals(1, again.size());
        assertFalse(again.getFirst().announced());
        assertEquals(List.of(), book.retry(ben, 6_000L, 5_000L, 0L, true));
    }

    @Test
    void aRetryAfterABusySendIsAnnouncedUntilASendReallyFails() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        assertFalse(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L)
                .getFirst().announced());
        book.retry(anna, 1_000L, 1_000L, 1_000L, true);
        assertTrue(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 2_000L)
                .getFirst().announced());
        assertEquals(List.of(), book.failed(anna, 2_000L, 1_000L, 3, true));
        assertFalse(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 3_000L)
                .getFirst().announced());
    }

    @Test
    void underSeveralQueuesABusyOrFailedSendKeepsThePlaceWhileThePlayerWaitsInAnotherQueueToo() {
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(SKYWARS, anna, List.of(), 0, false, 1_500L);

        assertEquals(List.of(), book.retry(anna, 2_000L, 1_000L, 1_000L, false));
        assertTrue(book.flightOf(anna).isEmpty());
        assertEquals(List.of(BEDWARS, SKYWARS), book.positions(anna).stream().map(QueuePosition::target).toList());
        assertEquals(List.of(anna), book.position(ben).map(QueuePosition::owner).stream().toList());

        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 3_000L);
        assertEquals(List.of(), book.failed(anna, 3_000L, 1_000L, 2, false));
        assertEquals(List.of(BEDWARS, SKYWARS), book.positions(anna).stream().map(QueuePosition::target).toList());

        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 5_000L);
        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(ben), QueueLeftEvent.Reason.FAILED)),
                book.failed(anna, 5_000L, 1_000L, 2, false));
        assertEquals(List.of(SKYWARS), book.positions(anna).stream().map(QueuePosition::target).toList());
    }

    @Test
    void aSendIsAnnouncedAgainAfterARealWaitOrADisconnect() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L);
        book.retry(anna, 1_000L, 1_000L, 1_000L, true);
        assertTrue(book.plan(slots(Map.of(BEDWARS, List.of())), target -> true, 2_000L).isEmpty());
        assertFalse(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 3_001L)
                .getFirst().announced());

        book.retry(anna, 4_000L, 1_000L, 1_000L, true);
        book.offline(anna, 4_500L);
        assertEquals(1, book.online(anna).size());
        assertFalse(book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 5_000L)
                .getFirst().announced());
    }

    @Test
    void aSecondJoinWhileTheUnitIsOnItsWayKeepsOnePlace() {
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.join(BEDWARS, cara, List.of(), 0, false, 200L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);

        QueueBook.Joined again = book.join(BEDWARS, anna, List.of(ben), 0, false, 1_100L);
        QueueBook.Joined member = book.join(BEDWARS, ben, List.of(), 0, false, 1_200L);

        assertEquals(QueueStatus.ALREADY_QUEUED, again.status());
        assertEquals(1, again.position().position());
        assertEquals(2, again.position().size());
        assertEquals(List.of(ben), again.position().party());
        assertEquals(QueueStatus.ALREADY_QUEUED, member.status());
        assertTrue(again.removed().isEmpty());
        assertEquals(1, book.size(BEDWARS));
        assertFalse(book.queued(anna));
        assertEquals(Optional.empty(), book.sending(anna, SKYWARS));
        assertEquals(QueueStatus.QUEUED, book.join(SKYWARS, anna, List.of(), 0, false, 1_300L).status());
    }

    @Test
    void aRetryOfAPlayerWhoWaitsForTheSameTargetInAnotherUnitKeepsThatPlace() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(anna), 0, true, 1_100L);

        assertEquals(List.of(), book.retry(anna, 1_200L, 1_000L, 1_000L, true));
        assertTrue(book.flightOf(anna).isEmpty());
        assertEquals(List.of(cara), book.positions(anna).stream().map(QueuePosition::owner).toList());
        assertEquals(1, book.size(BEDWARS));
    }

    @Test
    void aLandingOrFailureNeverReportsAPlaceForTheSameTargetAsLeft() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(anna), 0, true, 1_100L);

        assertEquals(List.of(), book.failed(anna, 1_200L, 1_000L, 1, true));
        assertEquals(List.of(anna), book.position(cara).orElseThrow().party());

        book.join(SKYWARS, ben, List.of(), 0, true, 1_300L);
        book.plan(slots(Map.of(SKYWARS, List.of(slot("sw-1", 1)))), target -> true, 1_400L);
        book.join(SKYWARS, dana, List.of(ben), 0, true, 1_500L);
        book.join(BEDWARS, emil, List.of(ben), 0, false, 1_600L);

        List<QueueBook.Removal> removed = book.landed(ben);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, ben, List.of(), QueueLeftEvent.Reason.SENT_ELSEWHERE)),
                removed);
        assertFalse(book.queued(ben));
        assertEquals(List.of(), book.position(dana).orElseThrow().party());
    }

    @Test
    void underOneQueuePerPlayerAJoinWhileTheSendIsOnItsWayGivesTheOldPlaceUpAsOtherQueue() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 2)))), target -> true, 1_000L);
        book.join(SKYWARS, anna, List.of(), 0, true, 1_100L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, anna, List.of(ben),
                QueueLeftEvent.Reason.OTHER_QUEUE)), book.retry(anna, 1_200L, 1_000L, 1_000L, true));
        assertEquals(List.of(SKYWARS), book.positions(anna).stream().map(QueuePosition::target).toList());

        book.join(BEDWARS, cara, List.of(), 0, true, 1_300L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 1)))), target -> true, 1_400L);
        book.join(SKYWARS, cara, List.of(), 0, true, 1_500L);
        assertEquals(List.of(new QueueBook.Removal(BEDWARS, cara, List.of(), QueueLeftEvent.Reason.OTHER_QUEUE)),
                book.failed(cara, 1_600L, 1_000L, 3, true));
    }

    @Test
    void aDroppedSendWhoseOwnerWaitsInAnotherUnitTakesItsMembersOutWithAnEvent() {
        UUID finn = UUID.randomUUID();
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.join(BEDWARS, dana, List.of(emil), 0, true, 200L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 4)))), target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(anna), 0, true, 1_100L);
        book.join(BEDWARS, finn, List.of(dana), 0, true, 1_200L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, ben, List.of(), QueueLeftEvent.Reason.PARTY_CHANGED)),
                book.retry(anna, 1_300L, 1_000L, 1_000L, true));
        assertEquals(List.of(new QueueBook.Removal(BEDWARS, emil, List.of(), QueueLeftEvent.Reason.PARTY_CHANGED)),
                book.failed(dana, 1_400L, 1_000L, 3, true));
        assertEquals(List.of(cara), book.positions(anna).stream().map(QueuePosition::owner).toList());
        assertEquals(List.of(finn), book.positions(dana).stream().map(QueuePosition::owner).toList());
        assertFalse(book.queued(ben));
        assertFalse(book.queued(emil));
        assertTrue(book.flightOf(anna).isEmpty());
        assertTrue(book.flightOf(dana).isEmpty());
    }

    @Test
    void aDroppedSendKeepsMembersWhoStillWaitForTheSameTargetInTheNewUnit() {
        UUID finn = UUID.randomUUID();
        UUID gina = UUID.randomUUID();
        book.join(BEDWARS, anna, List.of(ben, dana), 0, true, 100L);
        book.join(SKYWARS, emil, List.of(finn), 0, true, 200L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 3)), SKYWARS, List.of(slot("sw-1", 2)))),
                target -> true, 1_000L);
        book.join(BEDWARS, cara, List.of(anna, ben), 0, true, 1_100L);
        book.join(SKYWARS, gina, List.of(emil, finn), 0, true, 1_200L);

        assertEquals(List.of(new QueueBook.Removal(BEDWARS, dana, List.of(), QueueLeftEvent.Reason.PARTY_CHANGED)),
                book.retry(anna, 1_300L, 1_000L, 1_000L, true));
        assertEquals(List.of(), book.failed(emil, 1_400L, 1_000L, 3, true));
        assertEquals(List.of(cara), book.positions(ben).stream().map(QueuePosition::owner).toList());
        assertEquals(List.of(gina), book.positions(finn).stream().map(QueuePosition::owner).toList());
        assertFalse(book.queued(dana));
        assertTrue(book.flightOf(anna).isEmpty());
        assertTrue(book.flightOf(emil).isEmpty());
    }

    @Test
    void staffCanPushTheNextUnitEvenWhenPausedOrFull() {
        book.join(BEDWARS, anna, List.of(), 0, true, 100L);
        book.join(BEDWARS, ben, List.of(), 0, true, 200L);
        book.pause(BEDWARS);
        book.offline(anna, 300L);
        Optional<QueueBook.Assignment> pushed = book.force(BEDWARS, List.of(new QueueBook.Slot("bw-1",
                QueueBook.Slot.UNLIMITED, 1, 12)), 400L);
        assertEquals(ben, pushed.orElseThrow().owner());
        assertEquals(Optional.empty(), book.force(SKYWARS, List.of(slot("sw-1", 1)), 400L));
    }

    @Test
    void clearingRemovesEveryone() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.join(BEDWARS, cara, List.of(), 0, true, 200L);
        List<QueueBook.Removal> removed = book.clear(BEDWARS, QueueLeftEvent.Reason.CLEARED);
        assertEquals(2, removed.size());
        assertEquals(3, removed.stream().mapToInt(removal -> removal.players().size()).sum());
        assertEquals(0, book.size(BEDWARS));
        assertTrue(book.empty());
    }

    @Test
    void shownPositionIsTheBestOneOfEveryPlayer() {
        book.join(BEDWARS, emil, List.of(), 0, false, 50L);
        book.join(BEDWARS, anna, List.of(ben), 0, false, 100L);
        book.join(SKYWARS, ben, List.of(), 0, false, 200L);
        Map<UUID, QueuePosition> shown = book.shown();
        assertEquals(SKYWARS, shown.get(ben).target());
        assertEquals(2, shown.get(anna).position());
        assertEquals(3, shown.size());
    }

    @Test
    void staleFlightsAreReported() {
        book.join(BEDWARS, anna, List.of(ben), 0, true, 100L);
        book.plan(slots(Map.of(BEDWARS, List.of(slot("bw-1", 5)))), target -> true, 1_000L);
        assertTrue(book.stale(10_000L, 30_000L).isEmpty());
        List<QueueBook.Flight> stale = book.stale(31_000L, 30_000L);
        assertEquals(List.of(anna, ben), stale.getFirst().players());
        assertEquals("bw-1", book.flightOf(ben).orElseThrow().server());
    }
}
