// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.proxy.crypto.IdentifiedKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.admin.ProxyNode.Guest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MutedChatTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final String MUTED = "punishment.notice.mute";

    private ProxyNode proxy;
    private Guest steve;
    private MutedChat chat;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        proxy = new ProxyNode(folder.resolve("a"), new JsonFileDocumentStore(folder.resolve("shared")), null,
                Map.of("Steve", STEVE));
        steve = proxy.join(STEVE, "Steve", "203.0.113.7");
        chat = chat(false);
    }

    private MutedChat chat(boolean packetListener) {
        return new MutedChat(proxy.flow, Set.of("msg", "g", "hub", "c", "continue")::contains, packetListener, false);
    }

    private void mute() {
        proxy.console("mute Steve loud");
        assertTrue(steve.heard.contains(MUTED), steve.heard::toString);
        steve.heard.clear();
        proxy.reads = answer -> new CompletableFuture<>();
        proxy.activeReads = answer -> new CompletableFuture<>();
    }

    private PlayerChatEvent writes() {
        PlayerChatEvent event = new PlayerChatEvent(steve.player, "hello");
        chat.onChat(event);
        return event;
    }

    private CommandExecuteEvent types(String line, CommandExecuteEvent.SignedState signed) {
        CommandExecuteEvent event = new CommandExecuteEvent(steve.player, line,
                new CommandExecuteEvent.InvocationInfo(signed, CommandExecuteEvent.Source.PLAYER));
        chat.onCommand(event);
        return event;
    }

    private boolean passes(String line) {
        return types(line, CommandExecuteEvent.SignedState.UNSIGNED).getResult().isAllowed();
    }

    @Test
    void theChatPluginSeesARefusedMessageAndTheServerStillGetsItToStopIt() {
        mute();

        PlayerChatEvent event = writes();
        assertFalse(event.getResult().isAllowed());

        chat.afterChat(event);
        assertTrue(event.getResult().isAllowed());
        assertEquals(List.of(), steve.heard);
    }

    @Test
    void aMessageHuskChatTookFromThePacketStaysRefusedAndTheProxySaysWhy() {
        mute();
        chat = chat(true);

        PlayerChatEvent event = writes();
        chat.afterChat(event);

        assertFalse(event.getResult().isAllowed());
        assertEquals(List.of(MUTED), steve.heard);
    }

    @Test
    void whoIsNotMutedWritesAsBefore() {
        PlayerChatEvent event = writes();
        assertTrue(event.getResult().isAllowed());
        assertTrue(passes("msg Alex hi"));

        mute();
        proxy.reads = answer -> answer;
        proxy.console("unmute Steve");
        assertTrue(writes().getResult().isAllowed());
        assertTrue(passes("msg Alex hi"));
    }

    @Test
    void aMuteFromEarlierCountsFromTheArrivalOn() {
        proxy.console("mute Steve loud");
        steve = proxy.join(STEVE, "Steve", "203.0.113.7");
        assertTrue(writes().getResult().isAllowed());

        proxy.arrives(steve);

        assertFalse(writes().getResult().isAllowed());
    }

    @Test
    void aMessageAnotherPluginRefusedStaysRefused() {
        mute();
        PlayerChatEvent event = new PlayerChatEvent(steve.player, "hello");
        event.setResult(PlayerChatEvent.ChatResult.denied());

        chat.onChat(event);
        chat.afterChat(event);

        assertFalse(event.getResult().isAllowed());
    }

    @Test
    void theMessageCommandsOfOtherPluginsAreStoppedWithTheirText() {
        mute();

        assertFalse(passes("msg Alex hi"));
        assertFalse(passes("G hello"));
        assertEquals(List.of(MUTED, MUTED), steve.heard);
        assertTrue(passes("msg"));
        assertTrue(passes("tell Alex hi"));
        assertTrue(passes("hub now"));
    }

    @Test
    void onlyInCarbonChatTheShortCommandGoesOnWithAWhisper() {
        mute();

        assertFalse(passes("continue still here"));
        assertTrue(passes("c staff"));
        chat = new MutedChat(proxy.flow, Set.of("c")::contains, false, true);
        assertFalse(passes("c still here"));
    }

    @Test
    void aCommandThatWouldDisconnectThePlayerIsNeverDenied() {
        mute();

        assertTrue(types("msg Alex hi", CommandExecuteEvent.SignedState.SIGNED_WITH_ARGS).getResult().isAllowed());

        when(steve.player.getIdentifiedKey()).thenReturn(mock(IdentifiedKey.class));
        CommandExecuteEvent old = types("msg Alex hi", CommandExecuteEvent.SignedState.UNSUPPORTED);
        assertTrue(old.getResult().isAllowed());
        assertEquals(Optional.of("msg"), old.getResult().getCommand());
        assertEquals(List.of(MUTED), steve.heard);
    }

    @Test
    void theConfigOfHuskChatTellsWhetherItReadsPackets() throws IOException {
        assertFalse(MutedChat.huskChatReadsPackets(folder));
        Path file = Files.createDirectories(folder.resolve("huskchat")).resolve("config.yml");
        Files.writeString(file, "language: en-gb\nuse_packet_listening: true\n");
        assertTrue(MutedChat.huskChatReadsPackets(folder));
        Files.writeString(file, "use_packet_listening: false\n");
        assertFalse(MutedChat.huskChatReadsPackets(folder));
        Files.writeString(file, "language: en-gb\n");
        assertFalse(MutedChat.huskChatReadsPackets(folder));
    }
}
