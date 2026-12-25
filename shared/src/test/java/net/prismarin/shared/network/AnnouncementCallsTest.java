// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.prismarin.api.admin.AuditService;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import org.junit.jupiter.api.Test;

class AnnouncementCallsTest {

    private final UUID player = UUID.randomUUID();
    private final AnnouncementEndpoint proxy = mock(AnnouncementEndpoint.class);
    private final List<UUID> carriers = new ArrayList<>();
    private final AnnouncementCalls calls = new AnnouncementCalls(new ProxyLink() {
        @Override
        public CompletableFuture<JsonObject> call(NetworkCalls.Action action, JsonObject body, UUID avoid) {
            carriers.add(null);
            return send(action, body);
        }

        @Override
        public CompletableFuture<JsonObject> callAs(UUID carrier, NetworkCalls.Action action, JsonObject body) {
            carriers.add(carrier);
            return send(action, body);
        }
    });

    private CompletableFuture<JsonObject> send(NetworkCalls.Action action, JsonObject body) {
        JsonObject wire = JsonParser.parseString(body.toString()).getAsJsonObject();
        return AnnouncementCalls.dispatch(proxy, action, wire)
                .thenApply(answer -> JsonParser.parseString(answer.toString()).getAsJsonObject());
    }

    @Test
    void theChoiceTravelsThroughThePlayerAndBack() {
        when(proxy.choice(player)).thenReturn(CompletableFuture.completedFuture(
                new AnnouncementEndpoint.Choice(true, true)));
        when(proxy.choose(player, false)).thenReturn(CompletableFuture.completedFuture(
                new AnnouncementEndpoint.Choice(true, false)));

        assertEquals(new AnnouncementEndpoint.Choice(true, true), calls.choice(player).join());
        assertEquals(new AnnouncementEndpoint.Choice(true, false), calls.choose(player, false).join());
        assertEquals(List.of(player, player), carriers);
    }

    @Test
    void anUnreachableProxyMeansTheChoiceIsNotAvailable() {
        AnnouncementCalls offline = new AnnouncementCalls((action, body, avoid) ->
                CompletableFuture.failedFuture(new NoRouteException()));

        assertEquals(AnnouncementEndpoint.Choice.UNAVAILABLE, offline.choice(player).join());
        CompletionException failed = assertThrows(CompletionException.class,
                () -> offline.choose(player, true).join());
        assertTrue(failed.getCause() instanceof NoRouteException);
    }

    @Test
    void theDispatcherRefusesWhileTheProxyRunsNoAnnouncements() {
        RemoteDispatcher dispatcher = new RemoteDispatcher(mock(AuditService.class), Optional::empty,
                mock(RemoteDispatcher.NoticeSink.class), Optional::empty, Optional::empty, Optional::empty,
                Optional::empty, Optional::empty, Optional::empty, Optional::empty, Optional::empty);
        JsonObject body = new JsonObject();
        body.addProperty("player", player.toString());

        NetworkCalls.Answer answer = NetworkCalls.parseAnswer(dispatcher.dispatch(
                new NetworkCalls.Request(3, NetworkCalls.Action.ANNOUNCEMENT_CHOICE, body), "lobby-1").join())
                .orElseThrow();

        assertFalse(answer.ok());
        assertEquals(AnnouncementCalls.OFF, answer.error());
        verify(proxy, never()).choice(player);
    }

    @Test
    void theDispatcherAsksTheProxyEndpoint() {
        when(proxy.choose(player, true)).thenReturn(CompletableFuture.completedFuture(
                new AnnouncementEndpoint.Choice(true, true)));
        RemoteDispatcher dispatcher = new RemoteDispatcher(mock(AuditService.class), Optional::empty,
                mock(RemoteDispatcher.NoticeSink.class), Optional::empty, Optional::empty, Optional::empty,
                Optional::empty, Optional::empty, Optional::empty, Optional::empty, () -> Optional.of(proxy));
        JsonObject body = new JsonObject();
        body.addProperty("player", player.toString());
        body.addProperty("hidden", true);

        NetworkCalls.Answer answer = NetworkCalls.parseAnswer(dispatcher.dispatch(
                new NetworkCalls.Request(4, NetworkCalls.Action.ANNOUNCEMENT_CHOOSE, body), "lobby-1").join())
                .orElseThrow();

        assertTrue(answer.ok());
        assertTrue(answer.body().get("allowed").getAsBoolean());
        assertTrue(answer.body().get("hidden").getAsBoolean());
    }
}
