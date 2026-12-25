// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.remote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.prismarin.core.PrismarinCorePlugin;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class CommandOwnersTest {

    private final Plugin factions = plugin(true);
    private final Plugin prismarin = plugin(true);

    @Test
    void vanillaAndServerCommandsDoNotCount() {
        assertEquals(CommandOwners.Owner.NONE, CommandOwners.owner(null, plugin -> false));
        assertEquals(CommandOwners.Owner.NONE, CommandOwners.owner(mock(Command.class), plugin -> false));
    }

    @Test
    void aCommandOfAnotherPluginCountsAndOneOfPrismarinDoesNot() {
        assertEquals(CommandOwners.Owner.OTHER, CommandOwners.owner(command(factions), plugin -> plugin == prismarin));
        assertEquals(CommandOwners.Owner.PRISMARIN,
                CommandOwners.owner(command(prismarin), plugin -> plugin == prismarin));
    }

    @Test
    void aCommandLeftBehindByADisabledPluginDoesNotCount() {
        assertEquals(CommandOwners.Owner.NONE, CommandOwners.owner(command(plugin(false)), plugin -> false));
    }

    @Test
    void theReportOnlyNamesLabelsOtherPluginsOwn() {
        Map<String, CommandOwners.Owner> owners = Map.of(
                "f", CommandOwners.Owner.OTHER,
                "msg", CommandOwners.Owner.NONE,
                "friend", CommandOwners.Owner.PRISMARIN,
                "p", CommandOwners.Owner.OTHER);

        assertEquals(Set.of("f", "p"), CommandOwners.owned(List.of("f", "msg", "friend", "p", "party"),
                label -> owners.getOrDefault(label, CommandOwners.Owner.NONE)));
    }

    @Test
    void prismarinPluginsAreKnownByTheirPackage() {
        assertTrue(CommandOwners.prismarin(mock(PrismarinCorePlugin.class)));
        assertFalse(CommandOwners.prismarin(factions));
    }

    private static Plugin plugin(boolean enabled) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.isEnabled()).thenReturn(enabled);
        return plugin;
    }

    private static Command command(Plugin owner) {
        Command command = mock(Command.class, withSettings().extraInterfaces(PluginIdentifiableCommand.class));
        when(((PluginIdentifiableCommand) command).getPlugin()).thenReturn(owner);
        return command;
    }
}
