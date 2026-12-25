// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import java.util.List;
import java.util.Set;
import net.prismarin.velocity.platform.ProxyPlatform;
import org.junit.jupiter.api.Test;

class ProxyInfoCommandTest {

    private static CommandSource source(Set<String> permissions) {
        CommandSource source = mock(CommandSource.class);
        when(source.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.getArgument(0)));
        return source;
    }

    @Test
    void playersWithoutPermissionGetNoSuggestions() {
        assertEquals(List.of(), ProxyInfoCommand.actions(source(Set.of())));
    }

    @Test
    void suggestionsFollowThePermissions() {
        assertEquals(List.of("info", "migrate", "compat"), ProxyInfoCommand.actions(source(Set.of(
                ProxyInfoCommand.INFO_PERMISSION))));
        assertEquals(List.of("reload", "discord"), ProxyInfoCommand.actions(source(Set.of(
                ProxyPlatform.RELOAD_PERMISSION))));
        assertEquals(List.of("info", "migrate", "compat", "reload", "discord"), ProxyInfoCommand.actions(source(
                Set.of(ProxyInfoCommand.INFO_PERMISSION, ProxyPlatform.RELOAD_PERMISSION))));
    }
}
