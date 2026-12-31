// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@SuppressWarnings("deprecation")
class MuteListenerTest {

    private static final UUID STEVE = UUID.randomUUID();

    private final ModerationChannel channel = mock(ModerationChannel.class);
    private final MuteListener listener = new MuteListener(channel, mock(LocaleService.class,
            call -> call.getMethod().getReturnType() == Component.class ? Component.empty() : null),
            mock(ProfileService.class));
    private final Player steve = mock(Player.class);

    @BeforeEach
    void setUp() {
        when(steve.getUniqueId()).thenReturn(STEVE);
    }

    private void mute() {
        when(channel.mute(STEVE)).thenReturn(new ModerationChannel.Mute(0L, "loud", "P-1", ""));
    }

    @Test
    void aPluginOnTheOldChatEventGetsNothingFromAMutedPlayer() {
        AsyncPlayerChatEvent event = mock(AsyncPlayerChatEvent.class);
        when(event.getPlayer()).thenReturn(steve);

        listener.onOldChat(event);
        verify(event, never()).setCancelled(anyBoolean());

        mute();
        listener.onOldChat(event);
        verify(event).setCancelled(true);
        verify(steve).sendMessage(any(Component.class));
    }

    @ParameterizedTest
    @CsvSource({"/me hello, true", "/minecraft:me hello, true", "/Essentials:MSG Alex hi, true", "/r hi, true",
            "/msg, false", "/me, false", "/menu open, false", "/home base, false", "/, false"})
    void commandsThatCarryATextToOthersAreStopped(String line, boolean speaks) {
        assertEquals(speaks, MuteListener.speaks(line));

        PlayerCommandPreprocessEvent free = new PlayerCommandPreprocessEvent(steve, line, Set.of());
        listener.onCommand(free);
        assertEquals(false, free.isCancelled());

        mute();
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(steve, line, Set.of());
        listener.onCommand(event);
        assertEquals(speaks, event.isCancelled());
    }
}
