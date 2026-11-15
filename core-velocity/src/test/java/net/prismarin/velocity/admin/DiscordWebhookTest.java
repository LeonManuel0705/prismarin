package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class DiscordWebhookTest {

    @Test
    void textOfPlayersNeverPingsAnybody() {
        JsonObject body = DiscordWebhook.body("Report 1: Steve -> Alex: @everyone look <@&123> <@456>");

        assertEquals("Report 1: Steve -> Alex: @everyone look <@&123> <@456>", body.get("content").getAsString());
        assertTrue(body.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").isEmpty());
        assertEquals(1, body.getAsJsonObject("allowed_mentions").size());
    }

    @Test
    void longTextIsCutToTheDiscordLimit() {
        JsonObject body = DiscordWebhook.body("x".repeat(5_000));

        assertEquals(1_900, body.get("content").getAsString().length());
    }
}
