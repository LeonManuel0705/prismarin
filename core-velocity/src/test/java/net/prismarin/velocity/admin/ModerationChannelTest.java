package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModerationChannelTest {

    private static final UUID CARRIER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private final VanishRegistry vanish = new VanishRegistry();
    private final OperatorRegistry operators = new OperatorRegistry();
    private final ServerConnection connection = mock(ServerConnection.class);
    private ModerationChannel channel;

    @BeforeEach
    void setUp() {
        Player carrier = mock(Player.class);
        when(carrier.getUniqueId()).thenReturn(CARRIER);
        when(connection.getPlayer()).thenReturn(carrier);
        channel = new ModerationChannel(vanish, new PlayerLocaleRegistry());
        channel.trustOperators(operators);
    }

    private void receive(String type, UUID subject, String field) {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        message.addProperty("uuid", subject.toString());
        message.addProperty(field, true);
        channel.onPluginMessage(new PluginMessageEvent(connection, mock(Player.class), ModerationChannel.ID,
                message.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aServerOnlyReportsOperatorAndVanishForThePlayerWhoCarriesTheMessage() {
        receive("operator", OTHER, "op");
        receive("vanish", OTHER, "vanished");

        assertFalse(operators.operator(OTHER));
        assertFalse(vanish.vanished(OTHER));
    }

    @Test
    void theCarrierReportsHisOwnState() {
        receive("operator", CARRIER, "op");
        receive("vanish", CARRIER, "vanished");

        assertTrue(operators.operator(CARRIER));
        assertTrue(vanish.vanished(CARRIER));
    }
}
