// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.cacheddata.Result;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.node.Node;
import net.luckperms.api.util.Tristate;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class LuckPermsLoginHookTest {

    private static final String NODE = "prismarin.queue.bypass";

    private final UUID player = UUID.randomUUID();
    private final UserManager users = mock(UserManager.class);
    private final User user = mock(User.class, RETURNS_DEEP_STUBS);
    private final LuckPermsLoginHook hook = new LuckPermsLoginHook();
    private MockedStatic<LuckPermsProvider> provider;

    @BeforeEach
    void setUp() {
        LuckPerms luckPerms = mock(LuckPerms.class);
        when(luckPerms.getUserManager()).thenReturn(users);
        when(users.getUser(player)).thenReturn(user);
        provider = mockStatic(LuckPermsProvider.class);
        provider.when(LuckPermsProvider::get).thenReturn(luckPerms);
        answers(Tristate.FALSE, null);
    }

    @AfterEach
    void tearDown() {
        provider.close();
    }

    // Without a node LuckPerms gives the default of plugin.yml for everybody as if they were no operators.
    private void answers(Tristate value, Node node) {
        CachedPermissionData data = user.getCachedData().getPermissionData();
        Result<Tristate, Node> result = mock();
        when(result.result()).thenReturn(value);
        when(result.node()).thenReturn(node);
        when(data.checkPermission(anyString())).thenReturn(value);
        when(data.queryPermission(anyString())).thenReturn(result);
    }

    @Test
    void theDefaultOfLuckPermsIsNoAnswer() {
        assertEquals(Optional.empty(), hook.check(player, NODE));
    }

    @Test
    void aNodeOfThePlayerIs() {
        answers(Tristate.TRUE, mock(Node.class));
        assertEquals(Optional.of(true), hook.check(player, NODE));
        answers(Tristate.FALSE, mock(Node.class));
        assertEquals(Optional.of(false), hook.check(player, NODE));
    }

    @Test
    void anOperatorKeepsWhatOperatorsMayAtTheLogin() {
        OfflinePlayer operator = mock(OfflinePlayer.class);
        when(operator.getUniqueId()).thenReturn(player);
        Server server = mock(Server.class, RETURNS_DEEP_STUBS);
        when(server.getOperators()).thenReturn(Set.of(operator));
        when(server.getPluginManager().getPermission(NODE)).thenReturn(null);

        assertTrue(new LoginPermissions(server, hook::check).hasAny(player, List.of(NODE)));
    }
}
