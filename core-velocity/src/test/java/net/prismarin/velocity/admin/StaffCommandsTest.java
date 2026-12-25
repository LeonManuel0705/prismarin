// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StaffCommandsTest {

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player hidden = mock(Player.class);
    private final Player alex = mock(Player.class);
    private final VanishRegistry vanish = new VanishRegistry();
    private AdminContext context;

    @BeforeEach
    void setUp() {
        UUID uuid = UUID.randomUUID();
        when(hidden.getUniqueId()).thenReturn(uuid);
        when(hidden.getUsername()).thenReturn("Hidden");
        when(alex.getUniqueId()).thenReturn(UUID.randomUUID());
        when(alex.getUsername()).thenReturn("Alex");
        when(proxy.getPlayer("Hidden")).thenReturn(Optional.of(hidden));
        when(proxy.getAllPlayers()).thenReturn(List.of(hidden, alex));
        vanish.update(uuid, true, 1);
        context = new AdminContext(proxy, null, null, vanish, null, null, null, null, null);
    }

    private static Player staff(Set<String> permissions) {
        Player staff = mock(Player.class);
        when(staff.getUniqueId()).thenReturn(UUID.randomUUID());
        when(staff.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.getArgument(0)));
        return staff;
    }

    private static List<String> suggest(SimpleCommand command, CommandSource source) {
        SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
        when(invocation.source()).thenReturn(source);
        when(invocation.arguments()).thenReturn(new String[]{""});
        return command.suggest(invocation);
    }

    @Test
    void sendDoesNotFindAVanishedPlayerForStaffWhoCannotSeeHim() {
        assertTrue(StaffCommands.selectPlayers(context, staff(Set.of("prismarin.staff.send")), "Hidden").isEmpty());
        assertEquals(List.of(hidden), List.copyOf(StaffCommands.selectPlayers(context,
                staff(Set.of("prismarin.staff.send", VanishRegistry.SEE_PERMISSION)), "Hidden")));
    }

    @Test
    void sendingEverybodyStillMovesVanishedPlayers() {
        assertEquals(List.of(hidden, alex), List.copyOf(StaffCommands.selectPlayers(context,
                staff(Set.of("prismarin.staff.send")), "all")));
    }

    @Test
    void staffCommandsSuggestNoPlayerNamesWithoutTheirPermission() {
        Player player = staff(Set.of());

        assertEquals(List.of(), suggest(StaffCommands.find(context), player));
        assertEquals(List.of(), suggest(StaffCommands.goTo(context), player));
        assertEquals(List.of(), suggest(StaffCommands.send(context), player));
        assertEquals(List.of(), suggest(InfoCommands.playerInfo(context), player));
        assertEquals(List.of(), suggest(PunishmentCommands.history(context, null), player));
        assertEquals(List.of(), suggest(PunishmentCommands.check(context, null), player));
        assertEquals(List.of(), suggest(PunishmentCommands.revoke(context, null,
                net.prismarin.api.moderation.PunishmentType.BAN), player));
        assertEquals(List.of(), suggest(AltCommands.alts(context, null), player));
    }

    @Test
    void staffWithThePermissionGetTheNamesTheyMaySee() {
        assertEquals(List.of("Alex"), suggest(StaffCommands.find(context), staff(Set.of("prismarin.staff.find"))));
        assertEquals(List.of("Alex"), suggest(PunishmentCommands.check(context, null),
                staff(Set.of("prismarin.staff.check"))));
    }
}
