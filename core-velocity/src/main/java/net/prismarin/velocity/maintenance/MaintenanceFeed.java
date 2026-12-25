// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.network.MaintenanceView;
import net.prismarin.shared.network.MaintenanceWire;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.ProxyRemote;
import org.slf4j.Logger;

final class MaintenanceFeed {

    private final ProxyServer proxy;
    private final MaintenanceStore store;
    private final MessageBus bus;
    private final String id;
    private final boolean shared;
    private final Clock clock;
    private final Logger logger;
    private volatile long sentAt;
    private volatile boolean asked;

    MaintenanceFeed(ProxyServer proxy, MaintenanceStore store, MessageBus bus, String id, boolean shared, Clock clock,
                    Logger logger) {
        this.proxy = proxy;
        this.store = store;
        this.bus = bus;
        this.id = id;
        this.shared = shared;
        this.clock = clock;
        this.logger = logger;
        this.sentAt = clock.millis();
    }

    void start() {
        if (bus == null) {
            return;
        }
        try {
            bus.subscribe(MaintenanceWire.CHANNEL, this::heard);
        } catch (RuntimeException e) {
            logger.warn("Game servers that start get the maintenance within {} s, their question cannot be received",
                    MaintenanceMirror.RESEND.toSeconds(), e);
        }
    }

    void changed(List<MaintenanceTransition> transitions) {
        for (MaintenanceTransition transition : transitions) {
            send(MaintenanceWire.phase(transition.event(), clock.millis()));
        }
        sendView();
    }

    void tick() {
        if (asked || Math.abs(clock.millis() - sentAt) >= MaintenanceMirror.RESEND.toMillis()) {
            asked = false;
            sendView();
        }
    }

    void look() {
        send(MaintenanceWire.look());
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        if (bus == null && store.loaded()) {
            byte[] view = view().toString().getBytes(StandardCharsets.UTF_8);
            event.getPlayer().getCurrentServer()
                    .ifPresent(connection -> connection.sendPluginMessage(ModerationChannel.ID, view));
        }
    }

    private void sendView() {
        sentAt = clock.millis();
        if (store.loaded()) {
            send(view());
        }
    }

    private JsonObject view() {
        MaintenanceBook book = store.forBackends();
        return MaintenanceWire.view(new MaintenanceView(id, shared, book.revision(), book.overview()),
                clock.millis());
    }

    private void send(JsonObject message) {
        try {
            if (bus == null) {
                ProxyRemote.broadcast(proxy, message);
            } else {
                bus.publish(MaintenanceWire.CHANNEL, message.toString());
            }
        } catch (RuntimeException e) {
            logger.warn("The game servers could not be told about the maintenance: {}", e.getMessage());
        }
    }

    private void heard(NetworkMessage message) {
        JsonObject payload = JsonParser.parseString(message.payloadJson()).getAsJsonObject();
        if (MaintenanceWire.QUERY.equals(MaintenanceWire.event(payload))) {
            asked = true;
        }
    }
}
