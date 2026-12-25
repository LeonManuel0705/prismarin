// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.prismarin.api.reward.Reward;
import net.prismarin.lobby.api.ParkourGoal;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParkourRewardsTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000006");
    private static final long HOUR = 3_600_000L;
    private static final Reward FIRST = Reward.currency("coins", 100L);
    private static final Reward BEST = Reward.experience(10L);
    private static final Reward FAST = Reward.currency("gems", 1L);
    private static final Reward FASTER = Reward.currency("gems", 3L);
    private static final ParkourRewards REWARDS = new ParkourRewards(FIRST, BEST, Duration.ofHours(24),
            List.of(new ParkourGoal(60_000L, FAST), new ParkourGoal(45_000L, FASTER)));

    @TempDir
    Path directory;

    private final AtomicLong clock = new AtomicLong(1_700_000_000_000L);
    private JsonFileDocumentStore documents;
    private ParkourRewardLedger ledger;

    @BeforeEach
    void setUp() {
        documents = new JsonFileDocumentStore(directory);
        ledger = new ParkourRewardLedger(documents, clock::get);
    }

    @Test
    void goalTimesTakeUnitsOrMilliseconds() {
        assertEquals(OptionalLong.of(45_000L), ParkourGoalTimes.parse("45s"));
        assertEquals(OptionalLong.of(90_000L), ParkourGoalTimes.parse("1m30s"));
        assertEquals(OptionalLong.of(90_000L), ParkourGoalTimes.parse(" 1M 30S "));
        assertEquals(OptionalLong.of(45_500L), ParkourGoalTimes.parse("45.5s"));
        assertEquals(OptionalLong.of(45_250L), ParkourGoalTimes.parse("45.25s"));
        assertEquals(OptionalLong.of(3_600_000L), ParkourGoalTimes.parse("1h"));
        assertEquals(OptionalLong.of(3_723_004L), ParkourGoalTimes.parse("1h2m3s4ms"));
        assertEquals(OptionalLong.of(500L), ParkourGoalTimes.parse("500ms"));
        assertEquals(OptionalLong.of(60_500L), ParkourGoalTimes.parse("1m500ms"));
        assertEquals(OptionalLong.of(75_500L), ParkourGoalTimes.parse("75500"));
        for (String broken : new String[] {"", " ", "0", "0s", "-5s", "1m30", "soon", "1:30", "45 seconds", "1.5m",
                "s", "m"}) {
            assertEquals(OptionalLong.empty(), ParkourGoalTimes.parse(broken), broken);
        }
        assertEquals(OptionalLong.empty(), ParkourGoalTimes.parse(null));
    }

    @Test
    void goalsAreSortedAndCountAtOrUnderTheirTime() {
        assertEquals(List.of(45_000L, 60_000L), REWARDS.goals().stream().map(ParkourGoal::timeMillis).toList());
        assertEquals(List.of(45_000L, 60_000L), times(REWARDS.reached(45_000L)));
        assertEquals(List.of(60_000L), times(REWARDS.reached(45_001L)));
        assertEquals(List.of(60_000L), times(REWARDS.reached(60_000L)));
        assertEquals(List.of(), times(REWARDS.reached(60_001L)));
        assertEquals(Duration.ofHours(1), new ParkourRewards(null, null, Duration.ofMinutes(5), null).bestCooldown());
        assertEquals(ParkourRewards.MAX_BEST_COOLDOWN,
                new ParkourRewards(null, null, Duration.ofDays(9_999), null).bestCooldown());
        assertTrue(ParkourRewards.NONE.isEmpty());
        assertFalse(REWARDS.isEmpty());
    }

    @Test
    void onlyALaterBestTimeAsksForTheBestReward() {
        ParkourResult first = ParkourResult.of(50_000L, 0L, 0L, OptionalLong.empty());
        ParkourResult better = ParkourResult.of(50_000L, 52_000L, 4L, OptionalLong.empty());
        ParkourResult slower = ParkourResult.of(53_000L, 52_000L, 4L, OptionalLong.empty());

        assertEquals(new ParkourRewardLedger.Request(false, List.of(60_000L)),
                REWARDS.request(Optional.of(first), 50_000L));
        assertEquals(new ParkourRewardLedger.Request(true, List.of(60_000L)),
                REWARDS.request(Optional.of(better), 50_000L));
        assertEquals(new ParkourRewardLedger.Request(false, List.of(60_000L)),
                REWARDS.request(Optional.of(slower), 53_000L));
        assertEquals(new ParkourRewardLedger.Request(false, List.of(45_000L, 60_000L)),
                REWARDS.request(Optional.empty(), 44_000L));
        assertTrue(new ParkourRewards(FIRST, Reward.EMPTY, null, List.of()).request(Optional.of(better), 50_000L)
                .isEmpty());
    }

    @Test
    void thePayoutAddsFirstBestAndEveryNewGoal() {
        ParkourRewardLedger.Claim both = new ParkourRewardLedger.Claim(true, 0L, List.of(45_000L, 60_000L));

        assertEquals(FIRST, REWARDS.reward(true, ParkourRewardLedger.Claim.NONE));
        assertEquals(Reward.EMPTY, REWARDS.reward(false, ParkourRewardLedger.Claim.NONE));
        assertEquals(BEST.plus(FASTER).plus(FAST), REWARDS.reward(false, both));
        assertEquals(FIRST.plus(FAST), REWARDS.reward(true, new ParkourRewardLedger.Claim(false, 0L,
                List.of(60_000L))));
    }

    @Test
    void theBestRewardWaitsForItsCooldown() {
        ParkourRewardLedger.Request best = new ParkourRewardLedger.Request(true, List.of());
        Duration day = Duration.ofHours(24);

        assertEquals(new ParkourRewardLedger.Claim(true, 0L, List.of()),
                ledger.claim(PLAYER, "Leon", "jungle", best, day));
        long paid = clock.get();
        clock.addAndGet(5 * HOUR);
        assertEquals(new ParkourRewardLedger.Claim(false, paid + 24 * HOUR, List.of()),
                ledger.claim(PLAYER, "Leon", "jungle", best, day));
        assertEquals(OptionalLong.of(paid), ledger.lastBestReward(PLAYER, "jungle"));
        assertTrue(ledger.claim(PLAYER, "Leon", "tower", best, day).best());
        clock.addAndGet(19 * HOUR);
        assertTrue(ledger.claim(PLAYER, "Leon", "jungle", best, day).best());
        assertEquals(OptionalLong.of(clock.get()), ledger.lastBestReward(PLAYER, "jungle"));
    }

    @Test
    void everyGoalPaysOncePerPlayerAndCourse() {
        Duration day = Duration.ofHours(24);

        assertEquals(List.of(45_000L, 60_000L), ledger.claim(PLAYER, "Leon", "jungle",
                new ParkourRewardLedger.Request(false, List.of(60_000L, 45_000L)), day).goals());
        assertEquals(List.of(), ledger.claim(PLAYER, "Leon", "jungle",
                new ParkourRewardLedger.Request(false, List.of(45_000L, 60_000L)), day).goals());
        assertEquals(List.of(30_000L), ledger.claim(PLAYER, "Leon", "jungle",
                new ParkourRewardLedger.Request(false, List.of(30_000L, 45_000L)), day).goals());
        assertEquals(List.of(45_000L), ledger.claim(PLAYER, "Leon", "tower",
                new ParkourRewardLedger.Request(false, List.of(45_000L)), day).goals());
        assertEquals(Set.of(30_000L, 45_000L, 60_000L), ledger.reachedGoals(PLAYER, "jungle"));
    }

    @Test
    void aSecondServerOnTheSameStorageLosesTheClaim() {
        ParkourRewardLedger other = new ParkourRewardLedger(new JsonFileDocumentStore(directory), clock::get);
        ParkourRewardLedger.Request request = new ParkourRewardLedger.Request(true, List.of(45_000L));

        assertEquals(new ParkourRewardLedger.Claim(true, 0L, List.of(45_000L)),
                ledger.claim(PLAYER, "Leon", "jungle", request, Duration.ofHours(24)));
        ParkourRewardLedger.Claim lost = other.claim(PLAYER, "Leon", "jungle", request, Duration.ofHours(24));

        assertFalse(lost.best());
        assertTrue(lost.goals().isEmpty());
        assertEquals(clock.get() + 24 * HOUR, lost.bestAgainAt());
    }

    @Test
    void nothingIsWrittenWithoutAClaim() {
        assertEquals(ParkourRewardLedger.Claim.NONE, ledger.claim(PLAYER, "Leon", "jungle",
                ParkourRewardLedger.Request.NONE, Duration.ofHours(24)));
        assertTrue(documents.find(ParkourRewardLedger.COLLECTION, PLAYER.toString()).isEmpty());

        ledger.claim(PLAYER, "Leon", "jungle", new ParkourRewardLedger.Request(false, List.of(45_000L)),
                Duration.ofHours(24));
        JsonObject stored = JsonParser.parseString(documents.find(ParkourRewardLedger.COLLECTION,
                PLAYER.toString()).orElseThrow()).getAsJsonObject();

        assertEquals("Leon", stored.get("name").getAsString());
        assertEquals(clock.get(), stored.getAsJsonObject("courses").getAsJsonObject("jungle")
                .getAsJsonObject("goals").get("45000").getAsLong());
    }

    @Test
    void aBrokenDocumentStartsOverInsteadOfFailing() {
        documents.save(ParkourRewardLedger.COLLECTION, PLAYER.toString(), "{ not json");

        assertTrue(ledger.reachedGoals(PLAYER, "jungle").isEmpty());
        assertTrue(ledger.claim(PLAYER, "Leon", "jungle", new ParkourRewardLedger.Request(true, List.of()),
                Duration.ofHours(24)).best());
    }

    private static List<Long> times(List<ParkourGoal> goals) {
        return goals.stream().map(ParkourGoal::timeMillis).toList();
    }
}
