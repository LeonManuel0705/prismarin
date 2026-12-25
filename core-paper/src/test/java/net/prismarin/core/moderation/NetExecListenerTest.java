// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Logger;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NetExecListenerTest {

    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private final Server server = mock(Server.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final Logger logger = mock(Logger.class);
    private final List<String> warnings = new ArrayList<>();
    private Consumer<NetworkMessage> receiver;

    @BeforeEach
    void setUp() {
        when(server.getConsoleSender()).thenReturn(console);
        when(server.getScheduler()).thenReturn(scheduler);
        doAnswer(call -> {
            call.<Runnable>getArgument(1).run();
            return null;
        }).when(scheduler).runTask(any(), any(Runnable.class));
        doAnswer(call -> {
            warnings.add(call.getArgument(0));
            return null;
        }).when(logger).warning(anyString());
        PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(logger);
        CoreConfig config = mock(CoreConfig.class);
        when(config.serverId()).thenReturn("lobby-1");
        MessageBus bus = mock(MessageBus.class);
        doAnswer(call -> {
            receiver = call.getArgument(1);
            return null;
        }).when(bus).subscribe(eq(NetExecListener.CHANNEL), any());
        new NetExecListener(plugin, config, mock(ServerDirectory.class)).subscribe(bus);
    }

    private void receive(String target, Duration age) {
        receiver.accept(new NetworkMessage("m", NetExecListener.CHANNEL, "proxy",
                System.currentTimeMillis() - age.toMillis(),
                "{\"target\":\"" + target + "\",\"command\":\"say hi\",\"actor\":\"Leon\"}"));
    }

    private void ran() {
        verify(server).dispatchCommand(console, "say hi");
        assertEquals(List.of(), warnings);
    }

    @Test
    void aCommandRunsAtOnce() {
        receive("all", Duration.ZERO);

        ran();
    }

    @Test
    void aClockThatIsThirtySecondsBehindDoesNotMatter() {
        receive("lobby-1", Duration.ofSeconds(30));

        ran();
    }

    @Test
    void aClockThatIsAheadDoesNotMatter() {
        receive("server:lobby-1", Duration.ofHours(-1));

        ran();
    }

    @Test
    void anOldCommandIsIgnoredWithOneWarning() {
        receive("all", Duration.ofSeconds(75));

        verify(server, never()).dispatchCommand(any(), anyString());
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("75 seconds old"), warnings.getFirst());
        assertTrue(warnings.getFirst().contains("clocks"), warnings.getFirst());
    }

    @Test
    void aCommandForAnotherServerIsNoReasonToWarn() {
        receive("lobby-2", Duration.ofSeconds(75));

        verify(server, never()).dispatchCommand(any(), anyString());
        assertEquals(List.of(), warnings);
    }

    @Test
    void aServerThatHungDoesNotRunItLateEither() throws InterruptedException {
        List<Runnable> tasks = new ArrayList<>();
        doAnswer(call -> {
            tasks.add(call.getArgument(1));
            return null;
        }).when(scheduler).runTask(any(), any(Runnable.class));
        receive("all", Duration.ofMillis(59_800));
        assertEquals(1, tasks.size());
        Thread.sleep(300L);

        tasks.getFirst().run();

        verify(server, never()).dispatchCommand(any(), anyString());
        assertEquals(1, warnings.size());
    }
}
