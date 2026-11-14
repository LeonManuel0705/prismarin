package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import net.prismarin.api.playtime.AfkChangedEvent;
import net.prismarin.api.playtime.PlaytimeSession;
import org.junit.jupiter.api.Test;

class ActivityTrackerTest {

    private static final long START = 1_000_000L;
    private static final long AFK = Duration.ofMinutes(5).toMillis();

    private final UUID leon = UUID.randomUUID();
    private final UUID tim = UUID.randomUUID();
    private final TestClock clock = new TestClock(START);

    private ActivityTracker tracker(boolean countAfk) {
        return new ActivityTracker(clock, AFK, countAfk);
    }

    private static long seconds(ActivityTracker.Drain drain, UUID player) {
        return drain.credits().stream().filter(credit -> credit.player().equals(player))
                .mapToLong(ActivityTracker.Credit::seconds).sum();
    }

    @Test
    void wholeSecondsAreWrittenAndTheRestWaitsForTheNextDrain() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);

        clock.advanceMillis(1_500L);
        long first = seconds(tracker.drain(), leon);
        clock.advanceMillis(600L);
        long second = seconds(tracker.drain(), leon);
        clock.advanceMillis(900L);
        long third = seconds(tracker.drain(), leon);

        assertEquals(1L, first);
        assertEquals(1L, second);
        assertEquals(1L, third);
    }

    @Test
    void drainingTwiceNeverCountsTheSameTimeTwice() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));

        assertEquals(List.of(new ActivityTracker.Credit(leon, 60L)), tracker.drain().credits());
        assertTrue(tracker.drain().credits().isEmpty());

        clock.advance(Duration.ofSeconds(30));
        assertEquals(30L, seconds(tracker.drain(), leon));
    }

    @Test
    void everyPlayerIsCountedFromHisOwnJoin() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));
        tracker.join(tim);
        clock.advance(Duration.ofSeconds(30));

        ActivityTracker.Drain drain = tracker.drain();

        assertEquals(60L, seconds(drain, leon));
        assertEquals(30L, seconds(drain, tim));
    }

    @Test
    void afterTheAfkMinutesNothingCountsAndTheEventFires() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));

        List<AfkChangedEvent> changes = tracker.tick();

        assertEquals(List.of(new AfkChangedEvent(leon, true, Duration.ofMinutes(10).toMillis())), changes);
        assertTrue(tracker.afk(leon));
        assertTrue(tracker.tick().isEmpty());
        assertEquals(300L, seconds(tracker.drain(), leon));
        PlaytimeSession session = tracker.session(leon).orElseThrow();
        assertEquals(300L, session.playedSeconds());
        assertEquals(300L, session.afkSeconds());
        assertTrue(session.afk());
        assertEquals(START, session.startedAt());
        assertEquals(Duration.ofMinutes(10).toMillis(), session.idleMillis(clock.millis()));
    }

    @Test
    void activityEndsTheAfkAndCountingGoesOn() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));
        tracker.tick();
        clock.advance(Duration.ofMinutes(2));

        List<AfkChangedEvent> changes = tracker.activity(leon);
        clock.advance(Duration.ofMinutes(1));

        assertEquals(List.of(new AfkChangedEvent(leon, false, Duration.ofMinutes(12).toMillis())), changes);
        assertFalse(tracker.afk(leon));
        assertEquals(360L, seconds(tracker.drain(), leon));
        assertEquals(420L, tracker.session(leon).orElseThrow().afkSeconds());
    }

    @Test
    void activityKeepsAPlayerFromEverBecomingAfk() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        for (int minute = 0; minute < 30; minute++) {
            clock.advance(Duration.ofMinutes(4));
            assertTrue(tracker.activity(leon).isEmpty());
            assertTrue(tracker.tick().isEmpty());
        }

        assertEquals(Duration.ofMinutes(120).toSeconds(), seconds(tracker.drain(), leon));
        assertFalse(tracker.afk(leon));
    }

    @Test
    void afkIsNoticedEvenWhenNoTickRanInBetween() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(7));

        List<AfkChangedEvent> changes = tracker.activity(leon);

        long idle = Duration.ofMinutes(7).toMillis();
        assertEquals(List.of(new AfkChangedEvent(leon, true, idle), new AfkChangedEvent(leon, false, idle)),
                changes);
        assertEquals(300L, seconds(tracker.drain(), leon));
    }

    @Test
    void aDrainAlsoNoticesTheAfkAndReportsIt() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(8));

        ActivityTracker.Drain drain = tracker.drain();

        assertEquals(300L, seconds(drain, leon));
        assertEquals(List.of(new AfkChangedEvent(leon, true, Duration.ofMinutes(8).toMillis())), drain.changes());
        assertTrue(tracker.tick().isEmpty());
    }

    @Test
    void countAfkCountsTheAfkTimeToo() {
        ActivityTracker tracker = tracker(true);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));

        assertEquals(1, tracker.tick().size());
        assertEquals(600L, seconds(tracker.drain(), leon));
        PlaytimeSession session = tracker.session(leon).orElseThrow();
        assertEquals(600L, session.playedSeconds());
        assertEquals(300L, session.afkSeconds());
    }

    @Test
    void zeroAfkMinutesNeverMarksAnyone() {
        ActivityTracker tracker = new ActivityTracker(clock, 0L, false);
        tracker.join(leon);
        clock.advance(Duration.ofHours(1));

        assertTrue(tracker.tick().isEmpty());
        assertFalse(tracker.afk(leon));
        assertEquals(3_600L, seconds(tracker.drain(), leon));
    }

    @Test
    void nothingCountsAfterTheQuit() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));

        assertEquals(30L, tracker.quit(leon));
        clock.advance(Duration.ofSeconds(60));

        assertTrue(tracker.activity(leon).isEmpty());
        assertTrue(tracker.drain().credits().isEmpty());
        assertFalse(tracker.tracked(leon));
        assertTrue(tracker.session(leon).isEmpty());
        assertEquals(0L, tracker.quit(leon));
        assertEquals(30L, tracker.unflushed(leon));
        tracker.confirm(leon, 30L);
        assertEquals(0L, tracker.unflushed(leon));
    }

    @Test
    void aQuitAfterAfkOnlyCountsTheTimeBeforeIt() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(20));

        assertEquals(300L, tracker.quit(leon));
    }

    @Test
    void aNewJoinStartsAFreshSession() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(100));
        tracker.quit(leon);
        clock.advance(Duration.ofSeconds(10));

        assertTrue(tracker.join(leon));
        assertEquals(0L, tracker.session(leon).orElseThrow().playedSeconds());
        assertEquals(START + 110_000L, tracker.session(leon).orElseThrow().startedAt());
        clock.advance(Duration.ofSeconds(20));
        assertFalse(tracker.join(leon));
        assertEquals(20L, tracker.session(leon).orElseThrow().playedSeconds());
        assertEquals(20L, seconds(tracker.drain(), leon));
    }

    @Test
    void aFailedWriteIsCountedWithTheNextDrainOnce() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        assertEquals(60L, seconds(tracker.drain(), leon));
        assertEquals(60L, tracker.unflushed(leon));

        tracker.restore(leon, 60L);

        assertEquals(60L, tracker.unflushed(leon));
        assertEquals(60L, seconds(tracker.drain(), leon));
        tracker.confirm(leon, 60L);
        assertEquals(0L, tracker.unflushed(leon));
        assertTrue(tracker.drain().credits().isEmpty());
        assertEquals(60L, tracker.session(leon).orElseThrow().playedSeconds());
    }

    @Test
    void aFailedWriteAfterTheQuitIsKeptForTheNextDrain() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));
        long seconds = tracker.quit(leon);

        tracker.restore(leon, seconds);

        assertEquals(30L, tracker.unflushed(leon));
        assertEquals(List.of(new ActivityTracker.Credit(leon, 30L)), tracker.drain().credits());
        assertTrue(tracker.drain().credits().isEmpty());
        tracker.confirm(leon, 30L);
        assertEquals(0L, tracker.unflushed(leon));
    }

    @Test
    void unflushedTimeCoversPendingAndInFlightSeconds() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(45));
        assertEquals(45L, tracker.unflushed(leon));

        tracker.drain();
        assertEquals(45L, tracker.unflushed(leon));
        clock.advance(Duration.ofSeconds(15));
        assertEquals(60L, tracker.unflushed(leon));

        tracker.confirm(leon, 45L);
        assertEquals(15L, tracker.unflushed(leon));
    }

    @Test
    void readingTheSessionChangesNothing() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(6));

        assertTrue(tracker.session(leon).orElseThrow().afk());
        assertEquals(300L, tracker.unflushed(leon));
        assertEquals(1, tracker.tick().size());
    }

    @Test
    void switchingAfkOffWakesAfkPlayersUp() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(6));
        tracker.tick();

        List<AfkChangedEvent> changes = tracker.configure(0L, false);
        clock.advance(Duration.ofHours(1));

        assertEquals(List.of(new AfkChangedEvent(leon, false, Duration.ofMinutes(6).toMillis())), changes);
        assertFalse(tracker.afk(leon));
        assertTrue(tracker.tick().isEmpty());
        assertEquals(3_900L, seconds(tracker.drain(), leon));
    }

    @Test
    void aClockThatJumpsBackCountsNothingNegative() {
        ActivityTracker tracker = tracker(false);
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        clock.advance(Duration.ofSeconds(-120));

        assertTrue(tracker.drain().credits().isEmpty());
        clock.advance(Duration.ofSeconds(30));
        assertEquals(30L, seconds(tracker.drain(), leon));
        assertFalse(tracker.afk(leon));
    }
}
