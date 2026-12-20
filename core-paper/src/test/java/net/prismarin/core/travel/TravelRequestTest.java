package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;

class TravelRequestTest {

    private static final TravelSettings SETTINGS = TravelSettings.defaults("coins");
    private static final NetworkLocation HOME = new NetworkLocation("survival-1", "world", 0, 64, 0, 0f, 0f);

    @Test
    void anExactPlaceIsLocalOnlyOnItsServer() {
        TravelRequest request = new TravelRequest(TeleportKind.HOME, "base", new TravelRequest.Exact(HOME), SETTINGS,
                null, null, false, null);

        assertTrue(request.local("Survival-1", "survival"));
        assertFalse(request.local("survival-2", "survival"));
        assertEquals(Optional.of(HOME), request.location());
        assertEquals(PlaceRules.EVERYWHERE, request.rules());
        assertEquals("", request.bypassRulesPermission());
        assertEquals(Optional.empty(), request.retry());
    }

    @Test
    void aSpawnTargetIsLocalOnItsServerOrGroup() {
        TravelRequest group = spawn(QueueTarget.group("survival"));
        TravelRequest server = spawn(QueueTarget.server("lobby"));

        assertTrue(group.local("survival-2", "survival"));
        assertFalse(group.local("lobby", "lobby"));
        assertTrue(server.local("lobby", "lobby"));
        assertFalse(server.local("lobby-2", "lobby"));
        assertEquals(Optional.empty(), group.location());
    }

    @Test
    void settingsStayInRangeAndCanBeFree() {
        TravelSettings settings = new TravelSettings(-1, 1_000_000, false, true, 20L, " Gems ");

        assertEquals(0, settings.warmupSeconds());
        assertEquals(TravelSettings.MAX_COOLDOWN_SECONDS, settings.cooldownSeconds());
        assertEquals("gems", settings.currency());
        assertTrue(settings.paid());
        assertFalse(settings.free().paid());
        assertEquals("gems", settings.free().currency());
    }

    @Test
    void everyQueueAnswerHasAMessageOrNone() {
        assertEquals(Optional.empty(), TravelService.statusKey(QueueStatus.SENT));
        assertEquals(Optional.empty(), TravelService.statusKey(QueueStatus.QUEUED));
        assertEquals(Optional.empty(), TravelService.statusKey(QueueStatus.NOT_LEADER));
        assertEquals(Optional.of("teleport.server-offline"), TravelService.statusKey(QueueStatus.OFFLINE));
        assertEquals(Optional.of("teleport.server-full"), TravelService.statusKey(QueueStatus.NO_SERVER));
        assertEquals(Optional.of("teleport.unknown-server"), TravelService.statusKey(QueueStatus.UNKNOWN_TARGET));
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.FAILED));
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.DISABLED));
    }

    private static TravelRequest spawn(QueueTarget target) {
        return new TravelRequest(TeleportKind.SPAWN, "", new TravelRequest.ServerSpawn(target), SETTINGS,
                PlaceRules.EVERYWHERE, "", false, "/spawn");
    }

    @Test
    void onlyPlayersWhoCannotFlyAreKeptFromHighDrops() {
        assertEquals(SafeSpots.MAX_DROP, TravelService.maxDrop(false, GameMode.SURVIVAL));
        assertEquals(SafeSpots.MAX_DROP, TravelService.maxDrop(false, GameMode.ADVENTURE));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(true, GameMode.SURVIVAL));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(false, GameMode.CREATIVE));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(false, GameMode.SPECTATOR));
    }
}
