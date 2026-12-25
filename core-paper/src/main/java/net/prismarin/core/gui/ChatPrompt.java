// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

@Singleton
public final class ChatPrompt implements Listener {

    public static final long TIMEOUT_SECONDS = 30L;
    static final String CANCEL_WORD_KEY = "menu.prompt.cancel-word";
    private static final String ALWAYS_CANCELS = "cancel";

    private final PrismarinCorePlugin plugin;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final PromptAnswers<Question> open = new PromptAnswers<>();

    private record Question(Consumer<String> answer, Runnable cancelled, BukkitTask timeout) {
    }

    @Inject
    public ChatPrompt(PrismarinCorePlugin plugin, LocaleService locale, ProfileService profiles) {
        this.plugin = plugin;
        this.locale = locale;
        this.profiles = profiles;
    }

    public void ask(Player player, Consumer<String> answer) {
        ask(player, answer, () -> {
        });
    }

    public void ask(Player player, Consumer<String> answer, Runnable cancelled) {
        UUID uuid = player.getUniqueId();
        drop(uuid);
        Question[] self = new Question[1];
        BukkitTask timeout = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (self[0] != null && open.expire(uuid, self[0]) && player.isOnline()) {
                player.sendMessage(locale.render("menu.prompt.timeout", language(player)));
                self[0].cancelled().run();
            }
        }, TIMEOUT_SECONDS * 20L);
        self[0] = new Question(answer, cancelled, timeout);
        open.ask(uuid, self[0]).ifPresent(previous -> previous.timeout().cancel());
    }

    public boolean waiting(Player player) {
        return open.waiting(player.getUniqueId());
    }

    public String cancelWord(Player player) {
        return cancelWord(locale.raw(CANCEL_WORD_KEY, language(player)));
    }

    public void stop() {
        open.players().forEach(this::drop);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        if (take(event.getPlayer(), PromptAnswers.Source.MODERN,
                PlainTextComponentSerializer.plainText().serialize(event.message()))) {
            event.setCancelled(true);
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLegacyChat(AsyncPlayerChatEvent event) {
        if (take(event.getPlayer(), PromptAnswers.Source.LEGACY, event.getMessage())) {
            event.setCancelled(true);
        }
    }

    private boolean take(Player player, PromptAnswers.Source source, String message) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Question question = open.claim(uuid, source, now).orElse(null);
        if (question == null) {
            return open.echo(uuid, source, now);
        }
        question.timeout().cancel();
        String text = message == null ? "" : message.strip();
        boolean cancel = cancels(text, cancelWord(player));
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (cancel) {
                player.sendMessage(locale.render("menu.prompt.cancelled", language(player)));
                question.cancelled().run();
                return;
            }
            question.answer().accept(text);
        });
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        drop(event.getPlayer().getUniqueId());
    }

    static boolean cancels(String text, String word) {
        String typed = text == null ? "" : text.strip();
        return typed.equalsIgnoreCase(ALWAYS_CANCELS) || !word.isBlank() && typed.equalsIgnoreCase(word.strip());
    }

    static String cancelWord(String raw) {
        if (raw == null || raw.isBlank() || raw.equals(CANCEL_WORD_KEY)) {
            return ALWAYS_CANCELS;
        }
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    private void drop(UUID player) {
        open.drop(player).ifPresent(question -> question.timeout().cancel());
    }

    private Locale language(Player player) {
        return PlayerLocales.of(player, profiles);
    }
}
