package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackendCommandsTest {

    private static final UUID CARRIER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private final AtomicLong now = new AtomicLong(1_000_000L);
    private ModerationChannel channel;
    private BackendCommands backends;

    @BeforeEach
    void setUp() {
        channel = new ModerationChannel(new VanishRegistry(), new PlayerLocaleRegistry());
        backends = new BackendCommands(channel, now::get);
        backends.watch(List.of("msg", "tell", "f", "party"));
    }

    @Test
    void aReportOnlyKeepsTheCommandsPrismarinWatches() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg", "warp", "f")));

        assertTrue(backends.owned("survival", "msg"));
        assertTrue(backends.owned("survival", "f"));
        assertFalse(backends.owned("survival", "warp"));
        assertFalse(backends.owned("lobby", "msg"));
        assertEquals(Map.of("survival", Set.of("f", "msg")), backends.reports());
    }

    @Test
    void aNewReportReplacesTheOldOneAndGarbageCountsAsNothing() {
        backends.report("survival", CommandReports.report(CARRIER, List.of("msg")));
        JsonObject garbage = new JsonObject();
        garbage.addProperty("labels", "msg");

        backends.report("survival", garbage);

        assertFalse(backends.owned("survival", "msg"));
        assertEquals(Map.of(), backends.reports());
    }

    @Test
    void eachServerIsAskedAtMostOncePerMinute() {
        assertTrue(backends.query(CARRIER, "survival").isPresent());
        assertTrue(backends.query(OTHER, "survival").isEmpty());
        assertTrue(backends.query(OTHER, "lobby").isPresent());

        now.addAndGet(BackendCommands.ASK_AGAIN_MILLIS);

        JsonObject query = backends.query(OTHER, "survival").orElseThrow();
        assertEquals(CommandReports.QUERY, query.get("type").getAsString());
        assertEquals(OTHER.toString(), query.get("uuid").getAsString());
        assertEquals(Set.of("msg", "tell", "f", "party"), CommandReports.labels(query.get("labels")));
    }

    @Test
    void nothingIsAskedWhileNoCommandWantsToStepBack() {
        BackendCommands idle = new BackendCommands(new ModerationChannel(new VanishRegistry(),
                new PlayerLocaleRegistry()), now::get);

        assertTrue(idle.query(CARRIER, "survival").isEmpty());
    }

    @Test
    void theChannelOnlyAcceptsAReportCarriedByThePlayerItNames() {
        receive("survival", CARRIER, CommandReports.report(OTHER, List.of("msg")));
        assertFalse(backends.owned("survival", "msg"));

        receive("survival", CARRIER, CommandReports.report(CARRIER, List.of("msg")));
        assertTrue(backends.owned("survival", "msg"));
    }

    private void receive(String server, UUID carrierId, JsonObject message) {
        Player carrier = mock(Player.class);
        when(carrier.getUniqueId()).thenReturn(carrierId);
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getPlayer()).thenReturn(carrier);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(server,
                InetSocketAddress.createUnresolved("localhost", 25566)));
        channel.onPluginMessage(new PluginMessageEvent(connection, carrier, ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }
}
