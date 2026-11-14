package net.prismarin.api.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.prismarin.api.reward.Reward;
import org.junit.jupiter.api.Test;

class PlaytimeModelTest {

    private final UUID leon = UUID.randomUUID();

    @Test
    void groupsAreSortedMostPlayedFirst() {
        Map<String, Long> groups = new LinkedHashMap<>();
        groups.put("lobby", 600L);
        groups.put("Bedwars", 3_000L);
        groups.put("bedwars", 600L);
        groups.put("build", 0L);
        groups.put("skywars", 1_200L);

        Playtime playtime = new Playtime(leon, 5_400L, -1L, 900L, groups);

        assertEquals(List.of("bedwars", "skywars", "lobby"), List.copyOf(playtime.groups().keySet()));
        assertEquals(3_600L, playtime.group("BedWars"));
        assertEquals(0L, playtime.group("build"));
        assertEquals(0L, playtime.weekly());
        assertEquals(List.of("bedwars", "skywars"), List.copyOf(playtime.topGroups(2).keySet()));
        assertTrue(playtime.topGroups(0).isEmpty());
        assertFalse(playtime.isEmpty());
        assertTrue(Playtime.none(leon).isEmpty());
    }

    @Test
    void milestonesCountWholeHours() {
        PlaytimeMilestone milestone = new PlaytimeMilestone(10L, null);

        assertEquals(36_000L, milestone.seconds());
        assertSame(Reward.EMPTY, milestone.reward());
        assertTrue(milestone.reachedBy(36_000L));
        assertFalse(milestone.reachedBy(35_999L));
        assertThrows(IllegalArgumentException.class, () -> new PlaytimeMilestone(0L, Reward.EMPTY));
        assertThrows(IllegalArgumentException.class,
                () -> new PlaytimeMilestone(PlaytimeMilestone.MAX_HOURS + 1L, Reward.EMPTY));
    }

    @Test
    void aMilestoneEventCanChangeTheRewardOrCancelIt() {
        PlaytimeMilestone milestone = new PlaytimeMilestone(1L, Reward.currency("coins", 100L));
        PlaytimeMilestoneEvent event = new PlaytimeMilestoneEvent(leon, milestone, 3_700L);

        assertEquals(milestone.reward(), event.reward());
        assertEquals(1L, event.hours());
        assertEquals(3_700L, event.total());
        event.reward(Reward.currency("coins", 200L));
        assertEquals(Map.of("coins", 200L), event.reward().currencies());
        event.reward(null);
        assertSame(Reward.EMPTY, event.reward());
        assertFalse(event.isCancelled());
        event.setCancelled(true);
        assertTrue(event.isCancelled());
    }

    @Test
    void afkEventsAndSessionsNeverGoNegative() {
        assertEquals(0L, new AfkChangedEvent(leon, true, -5L).idleMillis());
        assertThrows(NullPointerException.class, () -> new AfkChangedEvent(null, false, 0L));
        PlaytimeSession session = new PlaytimeSession(leon, 1_000L, -1L, -1L, false, 4_000L);
        assertEquals(0L, session.playedSeconds());
        assertEquals(0L, session.afkSeconds());
        assertEquals(6_000L, session.idleMillis(10_000L));
        assertEquals(0L, session.idleMillis(3_000L));
    }

    @Test
    void theHolderGivesTheRegisteredService() {
        assertTrue(PlaytimeApi.service().isEmpty());
        PlaytimeService service = (PlaytimeService) Proxy.newProxyInstance(PlaytimeService.class.getClassLoader(),
                new Class<?>[]{PlaytimeService.class}, (proxy, method, args) -> null);
        PlaytimeApi.register(service);
        try {
            assertSame(service, PlaytimeApi.service().orElseThrow());
        } finally {
            PlaytimeApi.unregister();
        }
        assertTrue(PlaytimeApi.service().isEmpty());
        assertEquals("playtime", PlaytimeService.GAME);
        assertEquals("playtime.total", PlaytimeService.TOTAL);
    }
}
