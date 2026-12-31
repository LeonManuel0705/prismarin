// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.ProxyServer;

public final class ModerationChannelGuard {

    // Velocity passes a channel it does not know straight on, so this has to stand even when the start fails later.
    public static void register(Object plugin, ProxyServer proxy) {
        proxy.getChannelRegistrar().register(ModerationChannel.ID);
        proxy.getEventManager().register(plugin, new ModerationChannelGuard());
    }

    @Subscribe(order = PostOrder.FIRST)
    public void onPluginMessage(PluginMessageEvent event) {
        if (event.getIdentifier().equals(ModerationChannel.ID)) {
            event.setResult(PluginMessageEvent.ForwardResult.handled());
        }
    }
}
