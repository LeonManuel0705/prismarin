// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.proxy.Player;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class MutedChat {

    static final Set<String> COMMANDS = Set.of("msg", "m", "message", "tell", "whisper", "w", "pm", "dm", "t", "r",
            "reply", "continue", "mail", "global", "g", "local", "l", "pc", "partychat");
    // In CarbonChat it goes on writing to the last player, in HuskChat it only chooses a channel.
    private static final String CONTINUE = "c";

    private final PunishmentEnforcer enforcer;
    private final Predicate<String> foreignCommand;
    private final boolean packetListener;
    private final boolean carbon;
    private final Set<PlayerChatEvent> held = ConcurrentHashMap.newKeySet();

    public MutedChat(PunishmentFlow flow, Predicate<String> foreignCommand, boolean packetListener, boolean carbon) {
        this.enforcer = flow.enforcer();
        this.foreignCommand = foreignCommand;
        this.packetListener = packetListener;
        this.carbon = carbon;
    }

    public static boolean huskChatReadsPackets(Path plugins) {
        Path file = plugins.resolve("huskchat").resolve("config.yml");
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try {
            return YamlConfigurationLoader.builder().path(file).build().load().node("use_packet_listening")
                    .getBoolean(false);
        } catch (IOException e) {
            return false;
        }
    }

    @Subscribe(order = PostOrder.FIRST)
    public void onChat(PlayerChatEvent event) {
        if (!event.getResult().isAllowed()) {
            return;
        }
        Player player = event.getPlayer();
        enforcer.muted(player).ifPresent(mute -> {
            event.setResult(PlayerChatEvent.ChatResult.denied());
            if (packetListener) {
                enforcer.tellMuted(player, mute);
            } else {
                held.add(event);
            }
        });
    }

    // Velocity disconnects a player whose signed message stays denied, so his server stops it instead.
    @Subscribe(order = PostOrder.LAST)
    public void afterChat(PlayerChatEvent event) {
        if (held.remove(event)) {
            event.setResult(PlayerChatEvent.ChatResult.allowed());
        }
    }

    @Subscribe(order = PostOrder.FIRST)
    public void onCommand(CommandExecuteEvent event) {
        if (!(event.getCommandSource() instanceof Player player) || !event.getResult().isAllowed()) {
            return;
        }
        CommandExecuteEvent.InvocationInfo info = event.getInvocationInfo();
        if (info != null && info.signedState() == CommandExecuteEvent.SignedState.SIGNED_WITH_ARGS) {
            return;
        }
        String[] words = event.getCommand().strip().split("\\s+", 2);
        String label = words[0].toLowerCase(Locale.ROOT);
        boolean speaks = COMMANDS.contains(label) || carbon && label.equals(CONTINUE);
        if (words.length < 2 || !speaks || !foreignCommand.test(label)) {
            return;
        }
        enforcer.muted(player).ifPresent(mute -> {
            // Clients from 1.19 to 1.19.2 sign every command, denying one disconnects them as well.
            event.setResult(player.getIdentifiedKey() == null ? CommandExecuteEvent.CommandResult.denied()
                    : CommandExecuteEvent.CommandResult.command(label));
            enforcer.tellMuted(player, mute);
        });
    }
}
