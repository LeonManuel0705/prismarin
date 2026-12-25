// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscordWebhookTest {

    private static final String URL = "https://discord.com/api/webhooks/123456789012345678/" + FakeDiscord.TOKEN;

    private static DiscordWebhook webhook(String url) {
        return DiscordWebhook.parse("main", url, DiscordWebhook::secure).orElseThrow();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "main", "http://discord.com/api/webhooks/1/x", "https://", "https:// discord.com/x",
            "https://discord.com/api/webhooks/1/a b", "https://discord.com/%zz", "ftp://discord.com/x"})
    void anythingButAnHttpsAddressIsRefusedWithoutAnException(String url) {
        assertTrue(DiscordWebhook.parse("main", url, DiscordWebhook::secure).isEmpty());
    }

    @Test
    void theAddressStaysOutOfTextsAndKeys() {
        DiscordWebhook webhook = webhook("  " + URL + "\n");

        assertEquals("DiscordWebhook[main]", webhook.toString());
        assertEquals(16, webhook.fingerprint().length());
        assertFalse(URL.contains(webhook.fingerprint()));
        assertEquals(webhook(URL).fingerprint(), webhook.fingerprint());
        assertNotEquals(webhook(URL + "?thread_id=1").fingerprint(), webhook.fingerprint());
        assertEquals("a [webhook] b [webhook] c [webhook]", webhook.redact("a " + URL + " b " + FakeDiscord.TOKEN
                + " c /api/webhooks/123456789012345678/" + FakeDiscord.TOKEN));
    }

    @Test
    void discordIsAskedToConfirmEveryMessage() {
        assertEquals(URL + "?wait=true", webhook(URL).confirmed().toString());
        assertEquals(URL + "?thread_id=5&wait=true", webhook(URL + "?thread_id=5").confirmed().toString());
        assertEquals(URL + "?wait=false", webhook(URL + "?wait=false").confirmed().toString());
    }
}
