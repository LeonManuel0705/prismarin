package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerMaintenanceTest {

    private final Player player = mock(Player.class);
    private final RegisteredServer lobby = server("lobby");
    private final RegisteredServer bedwars = server("bw-1");
    private ServerMaintenance maintenance;

    @TempDir
    Path folder;

    private static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }

    private static RegisteredServer server(String name) {
        RegisteredServer server = mock(RegisteredServer.class);
        when(server.getServerInfo()).thenReturn(new ServerInfo(name,
                InetSocketAddress.createUnresolved("localhost", 25565)));
        return server;
    }

    @BeforeEach
    void setUp() {
        ServerDirectory directory = mock(ServerDirectory.class);
        when(directory.byName(anyString())).thenReturn(Optional.empty());
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.hasPermission(anyString())).thenReturn(false);
        maintenance = new ServerMaintenance(new JsonFileDocumentStore(folder), directory,
                new ProxyMessages(new Keys(), Locale.ENGLISH, new PlayerLocaleRegistry()));
        maintenance.toggle("server:bw-1", true);
    }

    private ServerPreConnectEvent connect(RegisteredServer original, ServerPreConnectEvent.ServerResult result) {
        ServerPreConnectEvent event = new ServerPreConnectEvent(player, original);
        event.setResult(result);
        maintenance.onPreConnect(event);
        return event;
    }

    @Test
    void theServerAnotherPluginSendsThePlayerToIsChecked() {
        ServerPreConnectEvent intoMaintenance = connect(lobby, ServerPreConnectEvent.ServerResult.allowed(bedwars));
        ServerPreConnectEvent awayFromIt = connect(bedwars, ServerPreConnectEvent.ServerResult.allowed(lobby));

        assertFalse(intoMaintenance.getResult().isAllowed());
        assertEquals(Optional.of(lobby), awayFromIt.getResult().getServer());
        verify(player, times(1)).sendMessage(any(Component.class));
    }

    @Test
    void aConnectionThatIsAlreadyDeniedGetsNoMaintenanceNotice() {
        ServerPreConnectEvent denied = connect(bedwars, ServerPreConnectEvent.ServerResult.denied());

        assertFalse(denied.getResult().isAllowed());
        verify(player, never()).sendMessage(any(Component.class));
    }
}
