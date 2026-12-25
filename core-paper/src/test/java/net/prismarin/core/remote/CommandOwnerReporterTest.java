// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.remote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.shared.network.CommandReports;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CommandOwnerReporterTest {

    private final PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
    private final Server server = mock(Server.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final CommandMap commands = mock(CommandMap.class);
    private final Player carrier = mock(Player.class);
    private final Player other = mock(Player.class);
    private final List<Runnable> later = new ArrayList<>();
    private final List<Long> delays = new ArrayList<>();
    private final CommandOwnerReporter reporter = new CommandOwnerReporter(plugin);

    @BeforeEach
    void setUp() {
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getCommandMap()).thenReturn(commands);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        });
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            later.add(invocation.getArgument(1, Runnable.class));
            delays.add(invocation.getArgument(2, Long.class));
            return null;
        });
        doReturn(List.of(carrier, other)).when(server).getOnlinePlayers();
        when(carrier.getUniqueId()).thenReturn(UUID.randomUUID());
        when(carrier.isOnline()).thenReturn(true);
        when(carrier.isConnected()).thenReturn(true);
        when(carrier.getListeningPluginChannels()).thenReturn(Set.of(ModerationChannel.ID));
        Command factions = new Foreign("f");
        when(commands.getCommand("f")).thenReturn(factions);
        reporter.onServerLoad(mock(ServerLoadEvent.class));
    }

    @Test
    void aChangedAnswerResendsTheCommandsOfEveryPlayerShortlyAfter() {
        ask("f", "friend");

        verify(carrier).sendPluginMessage(eq(plugin), eq(ModerationChannel.ID), any(byte[].class));
        assertEquals(List.of(2L), delays);
        verify(carrier, never()).updateCommands();
        runLater();
        verify(carrier).updateCommands();
        verify(other).updateCommands();
    }

    @Test
    void anUnchangedAnswerResendsOnlyTheCarrierAndOnlyWhenItNamesACommand() {
        ask("f");
        runLater();
        ask("f");
        runLater();

        verify(carrier, times(2)).updateCommands();
        verify(other, times(1)).updateCommands();
    }

    @Test
    void anEmptyAnswerAfterANonEmptyOneResendsToEveryone() {
        ask("f");
        runLater();
        when(commands.getCommand("f")).thenReturn(null);
        ask("f");
        runLater();

        verify(carrier, times(2)).updateCommands();
        verify(other, times(2)).updateCommands();
    }

    @Test
    void theFirstAnswerCountsAsAChangeAndARepeatedEmptyOneChangesNothing() {
        ask("friend");
        assertEquals(1, later.size());
        runLater();

        ask("friend");

        verify(carrier, times(2)).sendPluginMessage(eq(plugin), eq(ModerationChannel.ID), any(byte[].class));
        assertTrue(later.isEmpty());
        verify(other, times(1)).updateCommands();
    }

    @Test
    void aPlayerWhoLeftInTheMeantimeGetsNoResend() {
        ask("f");
        runLater();
        ask("f");
        when(carrier.isOnline()).thenReturn(false);

        runLater();

        verify(carrier, times(1)).updateCommands();
    }

    private void runLater() {
        List<Runnable> due = List.copyOf(later);
        later.clear();
        delays.clear();
        due.forEach(Runnable::run);
    }

    private void ask(String... labels) {
        reporter.onPluginMessageReceived(ModerationChannel.ID, carrier, CommandReports.query(carrier.getUniqueId(),
                List.of(labels)).toString().getBytes(StandardCharsets.UTF_8));
    }

    private static final class Foreign extends Command implements PluginIdentifiableCommand {

        private final Plugin owner = mock(Plugin.class);

        Foreign(String name) {
            super(name);
            when(owner.getName()).thenReturn("Factions");
            when(owner.isEnabled()).thenReturn(true);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }

        @Override
        public Plugin getPlugin() {
            return owner;
        }
    }
}
