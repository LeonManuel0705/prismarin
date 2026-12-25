// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.permission;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoginPermissionsTest {

    private final UUID player = UUID.randomUUID();
    private final Server server = mock(Server.class);
    private final PluginManager plugins = mock(PluginManager.class);

    @BeforeEach
    void setUp() {
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getOperators()).thenReturn(Set.of());
    }

    private LoginPermissions withLookup(Map<String, Boolean> known) {
        return new LoginPermissions(server, (uuid, node) -> uuid.equals(player)
                ? Optional.ofNullable(known.get(node))
                : Optional.empty());
    }

    private void operator() {
        OfflinePlayer op = mock(OfflinePlayer.class);
        when(op.getUniqueId()).thenReturn(player);
        when(server.getOperators()).thenReturn(Set.of(op));
    }

    @Test
    void grantedNodeAllows() {
        LoginPermissions permissions = withLookup(Map.of("a.b", true));
        assertTrue(permissions.hasAny(player, List.of("x.y", "a.b")));
    }

    @Test
    void grantedNodeNeedsNoOperatorList() {
        withLookup(Map.of("a.b", true)).hasAny(player, List.of("a.b"));
        verify(server, never()).getOperators();
    }

    @Test
    void explicitDenialBeatsOperator() {
        operator();
        assertFalse(withLookup(Map.of("a.b", false)).hasAny(player, List.of("a.b")));
    }

    @Test
    void undeclaredNodeFallsBackToOperator() {
        LoginPermissions permissions = withLookup(Map.of());
        assertFalse(permissions.hasAny(player, List.of("a.b")));
        operator();
        assertTrue(permissions.hasAny(player, List.of("a.b")));
    }

    @Test
    void declaredDefaultDecides() {
        when(plugins.getPermission("open")).thenReturn(new Permission("open", PermissionDefault.TRUE));
        when(plugins.getPermission("closed")).thenReturn(new Permission("closed", PermissionDefault.FALSE));
        LoginPermissions permissions = withLookup(Map.of());
        assertTrue(permissions.hasAny(player, List.of("open")));
        operator();
        assertFalse(permissions.hasAny(player, List.of("closed")));
    }

    @Test
    void noNodesDenies() {
        assertFalse(withLookup(Map.of()).hasAny(player, List.of()));
    }
}
