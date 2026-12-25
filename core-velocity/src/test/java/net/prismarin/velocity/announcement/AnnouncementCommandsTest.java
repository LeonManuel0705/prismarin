// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.List;
import java.util.Set;
import net.prismarin.api.announcement.Announcement;
import org.junit.jupiter.api.Test;

class AnnouncementCommandsTest {

    private static final AnnouncementSettings.Toggle OPEN = new AnnouncementSettings.Toggle(true, "");

    private static Player player(Set<String> permissions) {
        Player player = mock(Player.class);
        when(player.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.getArgument(0)));
        return player;
    }

    @Test
    void playersOnlySeeTheToggle() {
        Player player = player(Set.of());

        assertEquals(List.of("toggle", "help"), AnnouncementCommands.visible(OPEN, player));
        assertTrue(AnnouncementCommands.usable(AnnouncementCommands.visible(OPEN, player)));
        assertFalse(AnnouncementCommands.allowed(OPEN, player, "send"));
        assertFalse(AnnouncementCommands.allowed(OPEN, player, "dance"));
    }

    @Test
    void staffSeeWhatTheirPermissionsAllow() {
        Player staff = player(Set.of("prismarin.announcements.list", "prismarin.announcements.send"));

        assertEquals(List.of("toggle", "list", "send", "help"), AnnouncementCommands.visible(OPEN, staff));
        assertEquals("prismarin.announcements.reload", AnnouncementCommands.permission("reload"));
    }

    @Test
    void theConsoleGetsTheStaffActionsButNoToggle() {
        CommandSource console = mock(CommandSource.class);
        when(console.hasPermission(anyString())).thenReturn(true);

        assertEquals(List.of("list", "send", "reload", "help"), AnnouncementCommands.visible(OPEN, console));
    }

    @Test
    void aSwitchedOffOrPermissionBoundToggleHidesTheCommandFromPlayers() {
        Player player = player(Set.of());
        Player premium = player(Set.of("prismarin.premium"));
        AnnouncementSettings.Toggle off = new AnnouncementSettings.Toggle(false, "");
        AnnouncementSettings.Toggle bought = new AnnouncementSettings.Toggle(true, "prismarin.premium");

        assertEquals(List.of("help"), AnnouncementCommands.visible(off, player));
        assertFalse(AnnouncementCommands.usable(AnnouncementCommands.visible(off, player)));
        assertFalse(AnnouncementCommands.usable(AnnouncementCommands.visible(bought, player)));
        assertEquals(List.of("toggle", "help"), AnnouncementCommands.visible(bought, premium));
        Player staff = player(Set.of("prismarin.announcements.reload"));
        assertEquals(List.of("reload", "help"), AnnouncementCommands.visible(off, staff));
    }

    @Test
    void targetsAreListedAsGroupsAndServers() {
        Announcement announcement = Announcement.of("tip", "en", "Tip").withServers("lobby-1").withGroups("bedwars");

        assertEquals(List.of(new AnnouncementCommands.Target("group", "bedwars"),
                new AnnouncementCommands.Target("server", "lobby-1")), AnnouncementCommands.targets(announcement));
        assertEquals(List.of(), AnnouncementCommands.targets(Announcement.of("tip", "en", "Tip")));
    }

    @Test
    void suggestionsMatchThePrefix() {
        assertEquals(List.of("lobby-players", "lobby-tip"), AnnouncementCommands.filter(
                List.of("vote", "lobby-tip", "lobby-players"), "LOB"));
        assertTrue(AnnouncementCommands.filter(List.of("vote"), "x").isEmpty());
    }
}
