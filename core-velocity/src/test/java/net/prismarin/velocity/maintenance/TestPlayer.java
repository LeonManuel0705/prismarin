// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;

final class TestPlayer {

    final Player player = mock(Player.class);
    final String name;
    final UUID id;
    final Set<String> permissions;
    final List<String> messages = new ArrayList<>();
    final List<Component> components = new ArrayList<>();
    final List<BossBar> bars = new ArrayList<>();
    final List<String> titles = new ArrayList<>();
    RegisteredServer server;
    String disconnected;

    TestPlayer(String name, String... permissions) {
        this.name = name;
        this.id = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        this.permissions = new HashSet<>(Set.of(permissions));
        when(player.getUsername()).thenReturn(name);
        when(player.getUniqueId()).thenReturn(id);
        when(player.isActive()).thenAnswer(call -> disconnected == null);
        when(player.getEffectiveLocale()).thenReturn(Locale.ENGLISH);
        when(player.hasPermission(anyString())).thenAnswer(call ->
                this.permissions.contains(call.getArgument(0, String.class)));
        when(player.getCurrentServer()).thenAnswer(call -> Optional.ofNullable(server).map(TestPlayer::connection));
        doAnswer(call -> {
            components.add(call.getArgument(0));
            return messages.add(plain(call.getArgument(0)));
        }).when(player).sendMessage(any(Component.class));
        doAnswer(call -> {
            if (disconnected == null) {
                disconnected = plain(call.getArgument(0));
            }
            return null;
        }).when(player).disconnect(any(Component.class));
        doAnswer(call -> titles.add(plain(call.<Title>getArgument(0).title()) + " | "
                + plain(call.<Title>getArgument(0).subtitle()))).when(player).showTitle(any(Title.class));
        doAnswer(call -> bars.add(call.getArgument(0))).when(player).showBossBar(any(BossBar.class));
        doAnswer(call -> bars.remove(call.<BossBar>getArgument(0))).when(player).hideBossBar(any(BossBar.class));
    }

    String on() {
        return server == null ? "" : server.getServerInfo().getName();
    }

    List<String> heard() {
        List<String> heard = List.copyOf(messages);
        messages.clear();
        return heard;
    }

    static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static ServerConnection connection(RegisteredServer server) {
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServer()).thenReturn(server);
        when(connection.getServerInfo()).thenAnswer(call -> server.getServerInfo());
        return connection;
    }
}
