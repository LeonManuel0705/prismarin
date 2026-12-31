// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.Test;

class ModerationChannelGuardTest {

    private final ModerationChannelGuard guard = new ModerationChannelGuard();
    private final Player player = mock(Player.class);
    private final ServerConnection backend = mock(ServerConnection.class);

    @Test
    void aMessageOfAClientNeverReachesTheServer() {
        PluginMessageEvent event = new PluginMessageEvent(player, backend, ModerationChannel.ID, new byte[0]);

        guard.onPluginMessage(event);

        assertFalse(event.getResult().isAllowed());
    }

    @Test
    void otherChannelsPass() {
        PluginMessageEvent event = new PluginMessageEvent(player, backend,
                MinecraftChannelIdentifier.from("voicechat:request"), new byte[0]);

        guard.onPluginMessage(event);

        assertTrue(event.getResult().isAllowed());
    }

    @Test
    void theChannelStillReadsWhatAServerSays() {
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(backend.getPlayer()).thenReturn(player);
        VanishRegistry vanish = new VanishRegistry();
        ModerationChannel channel = new ModerationChannel(vanish, new PlayerLocaleRegistry());
        JsonObject message = new JsonObject();
        message.addProperty("type", "vanish");
        message.addProperty("uuid", uuid.toString());
        message.addProperty("vanished", true);
        PluginMessageEvent event = new PluginMessageEvent(backend, player, ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8));

        guard.onPluginMessage(event);
        channel.onPluginMessage(event);

        assertTrue(vanish.vanished(uuid));
        assertFalse(event.getResult().isAllowed());
    }
}
