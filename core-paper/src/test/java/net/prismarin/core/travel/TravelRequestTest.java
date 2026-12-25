// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.queue.QueuePosition;
import net.prismarin.api.queue.QueueResult;
import net.prismarin.api.queue.QueueStatus;
import net.prismarin.api.queue.QueueTarget;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.teleport.TeleportKind;
import net.prismarin.shared.network.CarrierLeftException;
import net.prismarin.shared.network.NoRouteException;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;

class TravelRequestTest {

    private static final TravelSettings SETTINGS = TravelSettings.defaults("coins");
    private static final NetworkLocation HOME = new NetworkLocation("survival-1", "world", 0, 64, 0, 0f, 0f);

    @Test
    void anExactPlaceIsLocalOnlyOnItsServer() {
        TravelRequest request = new TravelRequest(TeleportKind.HOME, "base", new TravelRequest.Exact(HOME), SETTINGS,
                null, null, false, null, null);

        assertTrue(request.local("Survival-1", "survival"));
        assertFalse(request.local("survival-2", "survival"));
        assertEquals(Optional.of(HOME), request.location());
        assertEquals(PlaceRules.EVERYWHERE, request.rules());
        assertEquals("", request.bypassRulesPermission());
        assertEquals(Optional.empty(), request.retry());
        assertEquals(ArrivalText.PLAIN, request.arrival());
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
    void aTeleportElsewhereGoesThroughTheQueueOfItsServerOrTarget() {
        TravelRequest home = new TravelRequest(TeleportKind.HOME, "base", new TravelRequest.Exact(HOME), SETTINGS,
                null, null, false, null, null);

        assertEquals(QueueTarget.server("survival-1"), home.target());
        assertEquals(QueueTarget.group("survival"), spawn(QueueTarget.group("survival")).target());
        assertEquals(QueueTarget.server("lobby"), spawn(QueueTarget.server("lobby")).target());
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
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.OFFLINE));
        assertEquals(Optional.of("teleport.server-unavailable"), TravelService.statusKey(QueueStatus.NO_SERVER));
        assertEquals(Optional.of("teleport.unknown-server"), TravelService.statusKey(QueueStatus.UNKNOWN_TARGET));
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.FAILED));
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.DISABLED));
        assertEquals(Optional.of("teleport.failed"), TravelService.statusKey(QueueStatus.CANCELLED));
        for (QueueStatus status : QueueStatus.values()) {
            assertEquals(status.waiting() || status == QueueStatus.SENT || status == QueueStatus.ALREADY_THERE
                    || status == QueueStatus.NOT_LEADER || status == QueueStatus.MAINTENANCE,
                    TravelService.statusKey(status).isEmpty(), status.id());
        }
    }

    @Test
    void aPendingTeleportStaysWhenThePlayerMayAlreadyBeOnHisWay() {
        QueueTarget arena = QueueTarget.server("arena");
        QueuePosition position = new QueuePosition(arena, UUID.randomUUID(), List.of(), 1, 1, 1, 0, false, 1L, true);

        assertEquals(TravelService.PendingFate.KEEP, TravelService.pendingFate(null,
                new CompletionException(new CarrierLeftException())));
        assertEquals(TravelService.PendingFate.KEEP, TravelService.pendingFate(QueueResult.sent("arena"), null));
        assertEquals(TravelService.PendingFate.EXTEND, TravelService.pendingFate(
                QueueResult.waiting(QueueStatus.QUEUED, position), null));
        assertEquals(TravelService.PendingFate.DROP, TravelService.pendingFate(null,
                new CompletionException(new NoRouteException())));
        assertEquals(TravelService.PendingFate.DROP, TravelService.pendingFate(null, null));
        assertEquals(TravelService.PendingFate.DROP, TravelService.pendingFate(
                QueueResult.of(QueueStatus.FAILED), null));
        assertEquals(TravelService.PendingFate.DROP, TravelService.pendingFate(
                QueueResult.of(QueueStatus.NO_SERVER), null));
    }

    @Test
    void theArrivalTextNamesTheOwnerOfAnotherHome() {
        assertEquals("teleport.arrived.home", ArrivalText.PLAIN.key(TeleportKind.HOME));
        assertEquals("teleport.arrived.home-other", ArrivalText.ownedBy("Steve").key(TeleportKind.HOME));
        assertEquals("teleport.arrived.home", ArrivalText.ownedBy(" ").key(TeleportKind.HOME));
        assertEquals("teleport.arrived.warp", ArrivalText.shown("<gold>Market</gold>").key(TeleportKind.WARP));
        assertEquals("teleport.arrived.spawn", ArrivalText.ownedBy("Steve").key(TeleportKind.SPAWN));
        assertEquals(new ArrivalText("", ""), new ArrivalText(null, null));
        assertEquals("<gold>Market</gold>", ArrivalText.shown(" <gold>Market</gold> ").display());
    }

    @Test
    void theFreePermissionAndUnknownCurrenciesChargeNothing() {
        assertEquals(50L, TravelService.due(50L, true, false));
        assertEquals(0L, TravelService.due(50L, true, true));
        assertEquals(0L, TravelService.due(50L, false, false));
        assertEquals(0L, TravelService.due(-5L, true, false));
        assertEquals(0L, TravelService.due(0L, true, false));
    }

    @Test
    void aCurrencyIsKnownWhenTheConfigListsIt() {
        List<Currency> currencies = List.of(Currency.COINS, Currency.GEMS);

        assertTrue(TravelService.known("coins", currencies));
        assertTrue(TravelService.known(" Gems ", currencies));
        assertFalse(TravelService.known("tokens", currencies));
        assertFalse(TravelService.known(null, currencies));
        assertFalse(TravelService.known("coins", List.of()));
    }

    private static TravelRequest spawn(QueueTarget target) {
        return new TravelRequest(TeleportKind.SPAWN, "", new TravelRequest.ServerSpawn(target), SETTINGS,
                PlaceRules.EVERYWHERE, "", false, "/spawn", ArrivalText.PLAIN);
    }

    @Test
    void onlyPlayersWhoCannotFlyAreKeptFromHighDrops() {
        assertEquals(SafeSpots.MAX_DROP, TravelService.maxDrop(false, GameMode.SURVIVAL));
        assertEquals(SafeSpots.MAX_DROP, TravelService.maxDrop(false, GameMode.ADVENTURE));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(true, GameMode.SURVIVAL));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(false, GameMode.CREATIVE));
        assertEquals(SafeSpots.ANY_DROP, TravelService.maxDrop(false, GameMode.SPECTATOR));
    }

    @Test
    void anArrivalWithoutSafeSpotKeepsTheSpawnButNotAHomeOrWarp() {
        QueueTarget survival = QueueTarget.group("survival");
        PendingTeleport spawn = PendingTeleport.of(spawn(survival), survival, SETTINGS, 60_000L);
        PendingTeleport home = PendingTeleport.to(TeleportKind.HOME, "base", ArrivalText.PLAIN, HOME, SETTINGS,
                60_000L);
        PendingTeleport warp = PendingTeleport.to(TeleportKind.WARP, "market", ArrivalText.PLAIN, HOME, SETTINGS,
                60_000L);
        TravelRequest unsafeHome = new TravelRequest(TeleportKind.HOME, "base", new TravelRequest.Exact(HOME),
                SETTINGS, null, null, true, null, null);

        assertTrue(TravelService.keepsTargetWithoutSafeSpot(spawn));
        assertFalse(TravelService.keepsTargetWithoutSafeSpot(home));
        assertFalse(TravelService.keepsTargetWithoutSafeSpot(warp));
        assertTrue(TravelService.keepsTargetWithoutSafeSpot(PendingTeleport.of(unsafeHome,
                QueueTarget.server("survival-1"), SETTINGS, 60_000L)));
    }
}
