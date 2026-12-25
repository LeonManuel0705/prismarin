// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.prismarin.api.playtime.ActivityKind;
import net.prismarin.api.playtime.AfkChangedEvent;
import net.prismarin.api.playtime.PlaytimeSession;
import org.junit.jupiter.api.Test;

class ActivityTrackerTest {

    private static final long START = 1_763_000_000_000L;
    private static final long AFK = Duration.ofMinutes(5).toMillis();
    private static final long PAUSE = Duration.ofMinutes(15).toMillis();
    private static final Set<ActivityKind> ALL = EnumSet.allOf(ActivityKind.class);

    private final UUID leon = UUID.randomUUID();
    private final UUID tim = UUID.randomUUID();
    private final TestClock clock = new TestClock(START);

    private ActivityTracker tracker() {
        return tracker(2);
    }

    private ActivityTracker tracker(int required) {
        return new ActivityTracker(clock, new ActivityTracker.Rules(AFK, required, ALL, PAUSE));
    }

    private static long active(ActivityTracker.Drain drain, UUID player) {
        return drain.credits().stream().filter(credit -> credit.player().equals(player))
                .mapToLong(credit -> credit.seconds().active()).sum();
    }

    private static long afk(ActivityTracker.Drain drain, UUID player) {
        return drain.credits().stream().filter(credit -> credit.player().equals(player))
                .mapToLong(credit -> credit.seconds().afk()).sum();
    }

    private void play(ActivityTracker tracker, UUID player, ActivityKind... kinds) {
        for (ActivityKind kind : kinds) {
            tracker.activity(player, kind);
        }
    }

    @Test
    void wholeSecondsAreWrittenAndTheRestWaitsForTheNextDrain() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);

        clock.advanceMillis(1_500L);
        long first = active(tracker.drain(), leon);
        clock.advanceMillis(600L);
        long second = active(tracker.drain(), leon);
        clock.advanceMillis(900L);
        long third = active(tracker.drain(), leon);

        assertEquals(1L, first);
        assertEquals(1L, second);
        assertEquals(1L, third);
    }

    @Test
    void drainingTwiceNeverCountsTheSameTimeTwice() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));

        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(1, drain.credits().size());
        assertEquals(new ActivityTracker.Seconds(60L, 0L), drain.credits().getFirst().seconds());
        assertTrue(tracker.drain().credits().isEmpty());

        clock.advance(Duration.ofSeconds(30));
        assertEquals(30L, active(tracker.drain(), leon));
    }

    @Test
    void everyPlayerIsCountedFromHisOwnJoin() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));
        tracker.join(tim);
        clock.advance(Duration.ofSeconds(30));

        ActivityTracker.Drain drain = tracker.drain();

        assertEquals(60L, active(drain, leon));
        assertEquals(30L, active(drain, tim));
    }

    @Test
    void withoutActivityTheTimeAfterTheAfkMinutesRunsIntoTheAfkTimer() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));

        List<AfkChangedEvent> changes = tracker.tick();

        assertEquals(List.of(new AfkChangedEvent(leon, true, Duration.ofMinutes(10).toMillis())), changes);
        assertTrue(tracker.afk(leon));
        assertTrue(tracker.tick().isEmpty());
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(300L, active(drain, leon));
        assertEquals(300L, afk(drain, leon));
        PlaytimeSession session = tracker.session(leon).orElseThrow();
        assertEquals(300L, session.playedSeconds());
        assertEquals(300L, session.afkSeconds());
        assertTrue(session.afk());
        assertEquals(START, session.startedAt());
        assertEquals(START, session.lastActivity());
    }

    @Test
    void twoKindsOfActivityKeepAPlayerActive() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        for (int round = 0; round < 30; round++) {
            clock.advance(Duration.ofMinutes(4));
            play(tracker, leon, ActivityKind.KEYS, ActivityKind.LOOK);
            assertTrue(tracker.tick().isEmpty());
        }

        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(Duration.ofMinutes(120).toSeconds(), active(drain, leon));
        assertEquals(0L, afk(drain, leon));
        assertFalse(tracker.afk(leon));
    }

    @Test
    void oneKindAloneIsNotEnough() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        for (int round = 0; round < 30; round++) {
            clock.advance(Duration.ofSeconds(20));
            play(tracker, leon, ActivityKind.CLICKS);
        }

        assertTrue(tracker.afk(leon));
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(300L, active(drain, leon));
        assertEquals(300L, afk(drain, leon));
    }

    @Test
    void theSameKindAgainAndAgainDoesNotCountTwice() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));
        tracker.tick();

        play(tracker, leon, ActivityKind.CLICKS, ActivityKind.CLICKS, ActivityKind.CLICKS);

        assertTrue(tracker.afk(leon));
    }

    @Test
    void aSecondKindEndsTheAfkAndCountingGoesOn() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));
        tracker.tick();
        clock.advance(Duration.ofMinutes(1));
        assertTrue(tracker.activity(leon, ActivityKind.LOOK).isEmpty());
        clock.advance(Duration.ofMinutes(1));

        List<AfkChangedEvent> changes = tracker.activity(leon, ActivityKind.CHAT);
        clock.advance(Duration.ofMinutes(1));

        assertEquals(List.of(new AfkChangedEvent(leon, false, Duration.ofMinutes(12).toMillis())), changes);
        assertFalse(tracker.afk(leon));
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(360L, active(drain, leon));
        assertEquals(420L, afk(drain, leon));
    }

    @Test
    void withOneRequiredKindEveryActivityCounts() {
        ActivityTracker tracker = tracker(1);
        tracker.join(leon);
        for (int round = 0; round < 10; round++) {
            clock.advance(Duration.ofMinutes(4));
            play(tracker, leon, ActivityKind.CLICKS);
        }

        assertFalse(tracker.afk(leon));
        assertEquals(2_400L, active(tracker.drain(), leon));
    }

    @Test
    void kindsThatAreOffNeverCount() {
        ActivityTracker tracker = new ActivityTracker(clock, new ActivityTracker.Rules(AFK, 2,
                EnumSet.of(ActivityKind.KEYS, ActivityKind.CHAT), PAUSE));
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));
        tracker.tick();

        play(tracker, leon, ActivityKind.LOOK, ActivityKind.CLICKS);
        assertTrue(tracker.afk(leon));
        play(tracker, leon, ActivityKind.KEYS, ActivityKind.CHAT);
        assertFalse(tracker.afk(leon));
    }

    @Test
    void requiredIsCappedAtTheKindsThatAreOn() {
        ActivityTracker.Rules rules = new ActivityTracker.Rules(AFK, 5, EnumSet.of(ActivityKind.KEYS), PAUSE);

        assertEquals(1, rules.required());
    }

    @Test
    void markActiveCountsAsEnoughActivityAtOnce() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(10));
        tracker.tick();

        List<AfkChangedEvent> changes = tracker.activity(leon);
        clock.advance(Duration.ofMinutes(4));

        assertEquals(1, changes.size());
        assertFalse(changes.getFirst().afk());
        assertFalse(tracker.afk(leon));
    }

    @Test
    void afkIsNoticedEvenWhenNoTickRanInBetween() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(7));

        List<AfkChangedEvent> changes = new ArrayList<>(tracker.activity(leon, ActivityKind.KEYS));
        changes.addAll(tracker.activity(leon, ActivityKind.LOOK));

        long idle = Duration.ofMinutes(7).toMillis();
        assertEquals(List.of(new AfkChangedEvent(leon, true, idle), new AfkChangedEvent(leon, false, idle)),
                changes);
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(300L, active(drain, leon));
        assertEquals(120L, afk(drain, leon));
    }

    @Test
    void aDrainAlsoNoticesTheAfkAndReportsIt() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(8));

        ActivityTracker.Drain drain = tracker.drain();

        assertEquals(300L, active(drain, leon));
        assertEquals(180L, afk(drain, leon));
        assertEquals(List.of(new AfkChangedEvent(leon, true, Duration.ofMinutes(8).toMillis())), drain.changes());
        assertTrue(tracker.tick().isEmpty());
    }

    @Test
    void zeroAfkMinutesNeverMarksAnyone() {
        ActivityTracker tracker = new ActivityTracker(clock, new ActivityTracker.Rules(0L, 2, ALL, PAUSE));
        tracker.join(leon);
        clock.advance(Duration.ofHours(1));

        assertTrue(tracker.tick().isEmpty());
        assertFalse(tracker.afk(leon));
        assertEquals(3_600L, active(tracker.drain(), leon));
    }

    @Test
    void nothingCountsAfterTheQuit() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));

        tracker.unmask(leon);
        ActivityTracker.Credit quit = tracker.quit(leon);
        assertEquals(new ActivityTracker.Seconds(30L, 0L), quit.seconds());
        assertEquals(new ActivityTracker.Seconds(30L, 0L), quit.day());
        assertEquals(START, quit.streak());
        assertEquals(START, quit.lastActive());
        clock.advance(Duration.ofSeconds(60));

        assertTrue(tracker.activity(leon, ActivityKind.KEYS).isEmpty());
        assertTrue(tracker.drain().credits().isEmpty());
        assertFalse(tracker.tracked(leon));
        assertTrue(tracker.session(leon).isEmpty());
        assertTrue(tracker.quit(leon).seconds().empty());
        assertEquals(new ActivityTracker.Seconds(30L, 0L), tracker.unflushed(leon));
        tracker.confirm(leon, new ActivityTracker.Seconds(30L, 0L));
        assertEquals(ActivityTracker.Seconds.NONE, tracker.unflushed(leon));
    }

    @Test
    void aQuitAfterAfkSplitsTheTime() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(20));
        tracker.unmask(leon);

        ActivityTracker.Credit quit = tracker.quit(leon);

        assertEquals(new ActivityTracker.Seconds(300L, 900L), quit.seconds());
        assertEquals(START, quit.lastActive());
    }

    @Test
    void aNewJoinStartsAFreshSession() {
        ActivityTracker tracker = tracker();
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
        assertEquals(20L, active(tracker.drain(), leon));
    }

    @Test
    void aFailedWriteIsCountedWithTheNextDrainOnce() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        ActivityTracker.Seconds written = new ActivityTracker.Seconds(60L, 0L);
        assertEquals(60L, active(tracker.drain(), leon));
        assertEquals(written, tracker.unflushed(leon));

        tracker.restore(leon, written);

        assertEquals(written, tracker.unflushed(leon));
        assertEquals(60L, active(tracker.drain(), leon));
        tracker.confirm(leon, written);
        assertEquals(ActivityTracker.Seconds.NONE, tracker.unflushed(leon));
        assertTrue(tracker.drain().credits().isEmpty());
        assertEquals(60L, tracker.session(leon).orElseThrow().playedSeconds());
    }

    @Test
    void aFailedWriteAfterTheQuitIsKeptForTheNextDrain() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));
        ActivityTracker.Seconds seconds = tracker.quit(leon).seconds();

        tracker.restore(leon, seconds);

        assertEquals(seconds, tracker.unflushed(leon));
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(1, drain.credits().size());
        assertEquals(seconds, drain.credits().getFirst().seconds());
        assertTrue(tracker.drain().credits().isEmpty());
        tracker.confirm(leon, seconds);
        assertEquals(ActivityTracker.Seconds.NONE, tracker.unflushed(leon));
    }

    @Test
    void unflushedTimeCoversPendingAndInFlightSeconds() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(45));
        assertEquals(45L, tracker.unflushed(leon).active());

        tracker.drain();
        assertEquals(45L, tracker.unflushed(leon).active());
        clock.advance(Duration.ofSeconds(15));
        assertEquals(60L, tracker.unflushed(leon).active());

        tracker.confirm(leon, new ActivityTracker.Seconds(45L, 0L));
        assertEquals(15L, tracker.unflushed(leon).active());
    }

    @Test
    void readingTheSessionChangesNothing() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(6));

        assertTrue(tracker.session(leon).orElseThrow().afk());
        assertEquals(new ActivityTracker.Seconds(300L, 60L), tracker.unflushed(leon));
        assertEquals(1, tracker.tick().size());
    }

    @Test
    void switchingAfkOffWakesAfkPlayersUp() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(6));
        tracker.tick();

        List<AfkChangedEvent> changes = tracker.configure(new ActivityTracker.Rules(0L, 2, ALL, PAUSE));
        clock.advance(Duration.ofHours(1));

        assertEquals(List.of(new AfkChangedEvent(leon, false, Duration.ofMinutes(6).toMillis())), changes);
        assertFalse(tracker.afk(leon));
        assertTrue(tracker.tick().isEmpty());
        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(3_900L, active(drain, leon));
        assertEquals(60L, afk(drain, leon));
    }

    @Test
    void aClockThatJumpsBackCountsNothingNegative() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        clock.advance(Duration.ofSeconds(-120));

        assertTrue(tracker.drain().credits().isEmpty());
        clock.advance(Duration.ofSeconds(30));
        assertEquals(30L, active(tracker.drain(), leon));
        assertFalse(tracker.afk(leon));
    }

    @Test
    void theStreakRunsThroughShortAfkPhases() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(12));
        tracker.tick();

        play(tracker, leon, ActivityKind.KEYS, ActivityKind.LOOK);

        assertEquals(START, tracker.streak(leon));
        assertEquals(Duration.ofMinutes(12).toSeconds(),
                tracker.session(leon).orElseThrow().streakSeconds(clock.millis()));
    }

    @Test
    void aLongAfkPhaseIsABreakAndStartsTheStreakAgain() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(16));
        tracker.tick();

        play(tracker, leon, ActivityKind.KEYS, ActivityKind.LOOK);

        assertEquals(clock.millis(), tracker.streak(leon));
    }

    @Test
    void aStreakFromAnotherServerGoesOnWhenThePauseWasShort() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        long earlier = START - Duration.ofHours(2).toMillis();

        assertTrue(tracker.continueStreak(leon, earlier, START - Duration.ofMinutes(3).toMillis()));
        assertEquals(earlier, tracker.streak(leon));
    }

    @Test
    void aStreakFromAnotherServerEndsAfterTheBreak() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);

        assertFalse(tracker.continueStreak(leon, START - Duration.ofHours(2).toMillis(),
                START - Duration.ofMinutes(15).toMillis()));
        assertEquals(START, tracker.streak(leon));
        assertFalse(tracker.continueStreak(tim, START - 1L, START - 1L));
        assertFalse(tracker.continueStreak(leon, 0L, 0L));
    }

    @Test
    void creditsCarryTheStreakAndTheLastActiveMoment() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(9));
        tracker.unmask(leon);

        ActivityTracker.Credit credit = tracker.drain().credits().getFirst();

        assertEquals(START, credit.streak());
        assertEquals(START, credit.lastActive());
    }

    @Test
    void aMaskedVisitCarriesNoStreakAndNoLastActivity() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(30));

        assertTrue(tracker.masked(leon));
        ActivityTracker.Credit credit = tracker.drain().credits().getFirst();
        assertEquals(0L, credit.streak());
        assertEquals(0L, credit.lastActive());
        assertEquals(30L, credit.seconds().active());
        clock.advance(Duration.ofSeconds(30));
        ActivityTracker.Credit quit = tracker.quit(leon);
        assertEquals(0L, quit.lastActive());
        assertEquals(30L, quit.day().active());
    }

    @Test
    void aFailedStatWriteDoesNotCountTheDayTwice() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        ActivityTracker.Credit first = tracker.drain().credits().getFirst();

        tracker.restore(leon, first.seconds());
        tracker.confirmDay(leon, first.day());
        ActivityTracker.Credit second = tracker.drain().credits().getFirst();

        assertEquals(new ActivityTracker.Seconds(60L, 0L), second.seconds());
        assertEquals(ActivityTracker.Seconds.NONE, second.day());
        assertEquals(ActivityTracker.Seconds.NONE, tracker.unflushedDay(leon));
    }

    @Test
    void aFailedDayWriteIsTriedAgainWithoutTheStats() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(60));
        ActivityTracker.Credit first = tracker.drain().credits().getFirst();
        tracker.confirm(leon, first.seconds());

        tracker.restoreDay(leon, first.day());
        assertEquals(new ActivityTracker.Seconds(60L, 0L), tracker.unflushedDay(leon));
        ActivityTracker.Credit second = tracker.drain().credits().getFirst();

        assertEquals(ActivityTracker.Seconds.NONE, second.seconds());
        assertEquals(new ActivityTracker.Seconds(60L, 0L), second.day());
    }

    @Test
    void aFailedDayWriteAfterTheQuitIsKept() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofSeconds(40));
        ActivityTracker.Credit quit = tracker.quit(leon);

        tracker.restoreDay(leon, quit.day());

        ActivityTracker.Drain drain = tracker.drain();
        assertEquals(1, drain.credits().size());
        assertEquals(new ActivityTracker.Seconds(40L, 0L), drain.credits().getFirst().day());
    }

    @Test
    void aLongAfkPhaseShowsNoTimeWithoutABreak() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(30));

        PlaytimeSession session = tracker.session(leon).orElseThrow();

        assertEquals(0L, session.streakSeconds(clock.millis()));
    }

    @Test
    void anAfkPlayerMovedToAnotherServerStaysAfkThere() {
        ActivityTracker tracker = tracker();
        long lastActive = START - Duration.ofMinutes(10).toMillis();
        tracker.join(leon);

        assertTrue(tracker.continueStreak(leon, START - Duration.ofHours(1).toMillis(), lastActive));
        List<AfkChangedEvent> changes = tracker.tick();

        assertEquals(1, changes.size());
        assertTrue(changes.getFirst().afk());
        assertTrue(tracker.afk(leon));
        clock.advance(Duration.ofMinutes(6));
        play(tracker, leon, ActivityKind.KEYS, ActivityKind.LOOK);
        assertEquals(clock.millis(), tracker.streak(leon));
        assertEquals(0L, tracker.drain().credits().getFirst().seconds().active());
    }

    @Test
    void anActiveSwitchKeepsTheGraceAndTheStreak() {
        ActivityTracker tracker = tracker();
        long earlier = START - Duration.ofHours(1).toMillis();
        tracker.join(leon);

        assertTrue(tracker.continueStreak(leon, earlier, START - 2_000L));
        clock.advance(Duration.ofMinutes(4));

        assertFalse(tracker.afk(leon));
        assertEquals(earlier, tracker.streak(leon));
    }

    @Test
    void theLastActivityIsTheLastMomentTheRuleHeld() {
        ActivityTracker tracker = tracker();
        tracker.join(leon);
        clock.advance(Duration.ofMinutes(2));
        play(tracker, leon, ActivityKind.KEYS, ActivityKind.LOOK);
        long played = clock.millis();
        clock.advance(Duration.ofMinutes(3));

        assertEquals(played, tracker.lastActive(leon));
        assertEquals(played, tracker.session(leon).orElseThrow().lastActivity());
    }
}
