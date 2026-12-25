// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.listener;

import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.server.ServerPing;
import com.velocitypowered.api.util.Favicon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.motd.MotdBuilder;
import net.prismarin.velocity.motd.MotdValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class PingListenerTest {

    private static final Favicon NORMAL = new Favicon("data:image/png;base64,normal");
    private static final Favicon CLOSED = new Favicon("data:image/png;base64,closed");

    @TempDir
    Path directory;

    private ProxyConfigStore config;
    private Optional<MotdValues> maintenance = Optional.empty();
    private Optional<Favicon> icon = Optional.of(CLOSED);

    @BeforeEach
    void setUp() throws IOException {
        Path file = directory.resolve("proxy.yml");
        Files.writeString(file, """
                motd:
                  line1: "one"
                  line2: "two"
                maintenance:
                  motd:
                    line1: "closed"
                    line2: "until %end%"
                  version-name: "Maintenance"
                max-players: 77
                lobby-server: "lobby"
                """);
        config = new ProxyConfigStore(file);
    }

    private ServerPing ping() {
        ProxyPingEvent event = new ProxyPingEvent(mock(InboundConnection.class), ServerPing.builder()
                .version(new ServerPing.Version(770, "Velocity")).description(Component.text("before"))
                .maximumPlayers(5).favicon(NORMAL).build());
        new PingListener(config, new MotdBuilder(), () -> maintenance, () -> icon).onProxyPing(event);
        return event.getPing();
    }

    private static String description(ServerPing ping) {
        return PlainTextComponentSerializer.plainText().serialize(ping.getDescriptionComponent());
    }

    @Test
    void anOpenNetworkKeepsItsVersionAndIcon() {
        ServerPing ping = ping();
        assertEquals("one\ntwo", description(ping));
        assertEquals(770, ping.getVersion().getProtocol());
        assertEquals(Optional.of(NORMAL), ping.getFavicon());
        assertEquals(77, ping.getPlayers().orElseThrow().getMax());
    }

    @Test
    void aClosedNetworkShowsItsTextsVersionAndIcon() {
        maintenance = Optional.of(new MotdValues("18:00", "1 h", ""));
        ServerPing ping = ping();
        assertEquals("closed\nuntil 18:00", description(ping));
        assertEquals(new ServerPing.Version(-1, "Maintenance"), ping.getVersion());
        assertEquals(Optional.of(CLOSED), ping.getFavicon());
    }

    @Test
    void withoutAnIconOfItsOwnTheNormalOneStays() {
        maintenance = Optional.of(new MotdValues("", "", ""));
        icon = Optional.empty();
        ServerPing ping = ping();
        assertEquals("closed", description(ping));
        assertEquals(Optional.of(NORMAL), ping.getFavicon());
    }
}
