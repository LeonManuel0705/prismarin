// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.prismarin.api.Prismarin;
import net.prismarin.api.PrismarinProvider;
import net.prismarin.api.moderation.PunishmentIssuedEvent;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.ModerationChannelGuard;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

class PrismarinVelocityPluginTest {

    @TempDir
    Path folder;

    private final ProxyServer proxy = mock(ProxyServer.class, RETURNS_DEEP_STUBS);
    private final EventManager listeners = mock(EventManager.class);
    private PrismarinVelocityPlugin plugin;

    @BeforeEach
    void setUp() throws IOException {
        Files.writeString(folder.resolve("config.yml"), "update-check:\n  enabled: false\n");
        when(proxy.getAllServers()).thenReturn(List.of());
        when(proxy.getAllPlayers()).thenReturn(List.of());
        when(proxy.getServer(anyString())).thenReturn(Optional.empty());
        when(proxy.getPlayer(any(UUID.class))).thenReturn(Optional.empty());
        when(proxy.getEventManager()).thenReturn(listeners);
        plugin = new PrismarinVelocityPlugin(proxy, mock(Logger.class), folder, null);
    }

    @AfterEach
    void tearDown() {
        plugin.onProxyShutdown(new ProxyShutdownEvent());
    }

    @Test
    void clientsStayOffTheModerationChannelWhenTheStartFails() {
        doThrow(new IllegalStateException("fault")).when(listeners).register(any(), any(PlayerLocaleRegistry.class));

        assertThrows(IllegalStateException.class, () -> plugin.onProxyInitialize(new ProxyInitializeEvent()));

        verify(proxy.getChannelRegistrar()).register(ModerationChannel.ID);
        ModerationChannelGuard guard = mockingDetails(listeners).getInvocations().stream()
                .flatMap(call -> Stream.of(call.getArguments())).filter(ModerationChannelGuard.class::isInstance)
                .map(ModerationChannelGuard.class::cast).findFirst().orElseThrow();
        PluginMessageEvent event = new PluginMessageEvent(mock(Player.class), mock(ServerConnection.class),
                ModerationChannel.ID, new byte[0]);
        guard.onPluginMessage(event);
        assertFalse(event.getResult().isAllowed());
    }

    @Test
    void theStopWaitsForWorkThatIsStillRunning() throws InterruptedException {
        plugin.onProxyInitialize(new ProxyInitializeEvent());
        Prismarin prismarin = PrismarinProvider.get();
        List<String> heard = new CopyOnWriteArrayList<>();
        CountDownLatch running = new CountDownLatch(1);
        prismarin.messageBus().subscribe("test", message -> heard.add(message.payloadJson()));
        prismarin.events().subscribe(PunishmentIssuedEvent.class, event -> {
            running.countDown();
            try {
                Thread.sleep(300L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            prismarin.messageBus().publish("test", "written");
        });
        prismarin.punishments().punish(UUID.randomUUID(), "Steve", PunishmentType.WARN, "test", "Leon",
                Duration.ZERO);
        assertTrue(running.await(10, TimeUnit.SECONDS));

        plugin.onProxyShutdown(new ProxyShutdownEvent());

        assertEquals(List.of("written"), heard);
    }
}
