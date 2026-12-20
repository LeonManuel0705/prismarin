package net.prismarin.core.gui;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
    private final Map<UUID, Question> open = new ConcurrentHashMap<>();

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
            if (self[0] != null && open.remove(uuid, self[0]) && player.isOnline()) {
                player.sendMessage(locale.render("menu.prompt.timeout", language(player)));
                self[0].cancelled().run();
            }
        }, TIMEOUT_SECONDS * 20L);
        self[0] = new Question(answer, cancelled, timeout);
        open.put(uuid, self[0]);
    }

    public boolean waiting(Player player) {
        return open.containsKey(player.getUniqueId());
    }

    public String cancelWord(Player player) {
        return cancelWord(locale.raw(CANCEL_WORD_KEY, language(player)));
    }

    public void stop() {
        open.keySet().forEach(this::drop);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Question question = open.remove(player.getUniqueId());
        if (question == null) {
            return;
        }
        event.setCancelled(true);
        question.timeout().cancel();
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).strip();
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
        Question question = open.remove(player);
        if (question != null) {
            question.timeout().cancel();
        }
    }

    private Locale language(Player player) {
        return PlayerLocales.of(player, profiles);
    }
}
