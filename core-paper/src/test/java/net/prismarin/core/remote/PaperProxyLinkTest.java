// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.remote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.RedisMessageBus;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.NoRouteException;
import net.prismarin.shared.network.Route;
import org.bukkit.Server;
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

    @Test
    void withoutAConnectionToRedisACallWithoutAPlayerFailsAtOnce() {
        Server server = mock(Server.class);
        when(server.isPrimaryThread()).thenReturn(true);
        when(server.getOnlinePlayers()).thenReturn(List.of());
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        when(plugin.getServer()).thenReturn(server);
        CoreConfig config = mock(CoreConfig.class);
        when(config.redisEnabled()).thenReturn(true);
        RedisMessageBus bus = mock(RedisMessageBus.class);
        PaperProxyLink link = new PaperProxyLink(plugin, mock(ModerationChannel.class), bus, new SimpleEventBus(),
                config, mock(MaintenanceMirror.class));

        CompletionException error = assertThrows(CompletionException.class,
                () -> link.call(NetworkCalls.Action.QUEUE_LIST, new JsonObject(), null).join());
        assertInstanceOf(NoRouteException.class, error.getCause());
        verify(bus, never()).publish(anyString(), anyString());

        when(bus.connected()).thenReturn(true);
        assertFalse(link.call(NetworkCalls.Action.QUEUE_LIST, new JsonObject(), null).isDone());
        verify(bus).publish(eq(NetworkCalls.BUS_REQUESTS), anyString());
    }

    private static Player player(boolean connected, Set<String> channels) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isConnected()).thenReturn(connected);
        when(player.getListeningPluginChannels()).thenReturn(channels);
        return player;
    }
}
