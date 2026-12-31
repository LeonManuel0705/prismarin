// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.moderation;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Locale;
import java.util.Set;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.moderation.Durations;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

@Singleton
public final class MuteListener implements Listener {

    // The commands of Minecraft and of plugins on this server that carry a text to others.
    private static final Set<String> COMMANDS = Set.of("me", "msg", "tell", "w", "teammsg", "tm", "m", "r", "reply",
            "whisper", "mail");

    private final ModerationChannel channel;
    private final LocaleService locale;
    private final ProfileService profiles;

    @Inject
    public MuteListener(ModerationChannel channel, LocaleService locale, ProfileService profiles) {
        this.channel = channel;
        this.locale = locale;
        this.profiles = profiles;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        silence(event.getPlayer(), event);
    }

    // Paper calls the old event first. Plugins that listen to it, for example for a chat in Discord, would still get
    // the message. The new event arrives cancelled after this one.
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOldChat(AsyncPlayerChatEvent event) {
        silence(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (speaks(event.getMessage())) {
            silence(event.getPlayer(), event);
        }
    }

    static boolean speaks(String message) {
        String[] words = message.substring(message.startsWith("/") ? 1 : 0).strip().split("\\s+", 2);
        String label = words[0].toLowerCase(Locale.ROOT);
        return words.length > 1 && COMMANDS.contains(label.substring(label.lastIndexOf(':') + 1));
    }

    private void silence(Player player, Cancellable event) {
        ModerationChannel.Mute mute = channel.mute(player.getUniqueId());
        if (mute == null) {
            return;
        }
        event.setCancelled(true);
        String remaining = mute.until() <= 0L ? "∞" : Durations.format(mute.until() - System.currentTimeMillis());
        player.sendMessage(locale.render("moderation.muted", PlayerLocales.of(player, profiles),
                Placeholder.unparsed("reason", mute.reason()), Placeholder.unparsed("remaining", remaining),
                Placeholder.unparsed("id", mute.id()), Placeholder.unparsed("appeal", mute.appeal())));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        channel.forget(event.getPlayer().getUniqueId());
    }
}
