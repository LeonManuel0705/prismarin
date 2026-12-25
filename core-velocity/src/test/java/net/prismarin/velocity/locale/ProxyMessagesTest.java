// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.locale;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProxyMessagesTest {

    private final RecordingLocaleService localeService = new RecordingLocaleService();
    private final PlayerLocaleRegistry registry = new PlayerLocaleRegistry();
    private final ProxyMessages messages = new ProxyMessages(localeService, Locale.GERMAN, registry);

    @Test
    void prefersTheLanguageChosenOnTheBackend() {
        Player player = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getEffectiveLocale()).thenReturn(Locale.ENGLISH);
        registry.update(uuid, "de", "lobby");
        assertEquals(Locale.GERMAN, messages.localeOf(player));
    }

    @Test
    void usesEffectiveLocaleOfPlayers() {
        Player player = mock(Player.class);
        when(player.getEffectiveLocale()).thenReturn(Locale.ENGLISH);
        messages.render(player, "hub.connected");
        assertEquals(Locale.ENGLISH, localeService.lastLocale);
    }

    @Test
    void fallsBackToDefaultLocaleForConsole() {
        CommandSource console = mock(CommandSource.class);
        messages.render(console, "hub.connected");
        assertEquals(Locale.GERMAN, localeService.lastLocale);
    }

    @Test
    void fallsBackWhenPlayerLocaleUnknown() {
        Player player = mock(Player.class);
        when(player.getEffectiveLocale()).thenReturn(null);
        assertEquals(Locale.GERMAN, messages.localeOf(player));
    }

    @Test
    void sendsRenderedComponentToSource() {
        Player player = mock(Player.class);
        when(player.getEffectiveLocale()).thenReturn(Locale.ENGLISH);
        messages.send(player, "hub.connected");
        verify(player).sendMessage(Component.text("hub.connected"));
    }

    private static final class RecordingLocaleService implements LocaleService {

        private Locale lastLocale;

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            lastLocale = locale;
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            lastLocale = locale;
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }
}
