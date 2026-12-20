package net.prismarin.core.remote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.shared.network.Route;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class PaperProxyLinkTest {

    private final Player subject = player(true, Set.of(ModerationChannel.ID, "minecraft:brand"));
    private final Player other = player(true, Set.of(ModerationChannel.ID));

    @Test
    void aPlayerWhoListensOnTheChannelCarriesHisOwnCall() {
        assertTrue(PaperProxyLink.canCarry(subject));
        assertEquals(Optional.of(subject.getUniqueId()),
                PaperProxyLink.pick(List.of(other, subject), subject.getUniqueId(), null, true).player());
    }

    @Test
    void aJoiningPlayerTheProxyHasNotRegisteredYetLeavesHisCallToAnotherPlayer() {
        Player joining = player(true, Set.of("minecraft:brand"));

        assertFalse(PaperProxyLink.canCarry(joining));
        assertEquals(Optional.of(other.getUniqueId()),
                PaperProxyLink.pick(List.of(joining, other), joining.getUniqueId(), null, false).player());
        assertEquals(Optional.of(other.getUniqueId()),
                PaperProxyLink.pick(List.of(joining, other), null, null, false).player());
    }

    @Test
    void aQuittingPlayerLeavesHisCallToAnotherPlayer() {
        Player quitting = player(false, Set.of(ModerationChannel.ID));

        assertFalse(PaperProxyLink.canCarry(quitting));
        assertEquals(Optional.of(other.getUniqueId()),
                PaperProxyLink.pick(List.of(quitting, other), quitting.getUniqueId(), null, false).player());
    }

    @Test
    void withoutAnyoneElseTheCallTakesTheBusOrHasNoRoute() {
        Player joining = player(true, Set.of());
        Player quitting = player(false, Set.of(ModerationChannel.ID));

        assertEquals(Route.BUS, PaperProxyLink.pick(List.of(joining, quitting), joining.getUniqueId(), null, true));
        assertFalse(PaperProxyLink.pick(List.of(joining, quitting), quitting.getUniqueId(), null, false).reachable());
    }

    private static Player player(boolean connected, Set<String> channels) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isConnected()).thenReturn(connected);
        when(player.getListeningPluginChannels()).thenReturn(channels);
        return player;
    }
}
