// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.mention.MentionEvent;
import net.prismarin.api.mention.MentionService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.api.ChatDecorator;
import net.prismarin.core.chat.ChatDecorations;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.core.nick.NickRegistry;
import net.prismarin.core.vanish.VanishService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

@Singleton
public final class PaperMentions implements Listener, ChatDecorator {

    private static final int DECORATOR_PRIORITY = 1_000;
    private static final String ACTION_BAR = "mentions.actionbar";
    private static final String ACTION_BAR_EVERYONE = "mentions.actionbar-everyone";

    private final PrismarinCorePlugin plugin;
    private final MentionPreferences preferences;
    private final VanishService vanish;
    private final NickRegistry nicks;
    private final ChatDecorations chat;
    private final ModuleState modules;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final EventBus events;
    private final MentionCooldowns cooldowns = new MentionCooldowns(Clock.systemUTC());
    private final Map<UUID, Delivery> deliveries = new ConcurrentHashMap<>();
    private final PlainTextComponentSerializer plainText = PlainTextComponentSerializer.plainText();
    private volatile Setup setup;
    private volatile Subscription decoration;

    @Inject
    public PaperMentions(PrismarinCorePlugin plugin, MentionPreferences preferences, VanishService vanish,
                         NickRegistry nicks, ChatDecorations chat, ModuleState modules, LocaleService locale,
                         ProfileService profiles, EventBus events) {
        this.plugin = plugin;
        this.preferences = preferences;
        this.vanish = vanish;
        this.nicks = nicks;
        this.chat = chat;
        this.modules = modules;
        this.locale = locale;
        this.profiles = profiles;
        this.events = events;
        this.setup = Setup.of(MentionSettings.load(file()));
    }

    public void start() {
        report(setup.settings());
        if (modules.enabled(CoreModules.CHAT)) {
            decoration = chat.register(this, DECORATOR_PRIORITY);
        }
    }

    public void stop() {
        Subscription registered = decoration;
        decoration = null;
        if (registered != null) {
            registered.unsubscribe();
        }
        deliveries.clear();
        cooldowns.clear();
    }

    public void reload() {
        MentionSettings fresh = MentionSettings.load(file());
        report(fresh);
        setup = Setup.of(fresh);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        UUID senderId = sender.getUniqueId();
        Setup current = setup;
        String text = plainText.serialize(event.message());
        MentionScan scan = scan(current, sender, text, event.viewers());
        if (scan.empty()) {
            deliveries.remove(senderId);
            return;
        }
        Map<UUID, List<MentionSpan>> highlights = new HashMap<>();
        List<Ping> pings = new ArrayList<>();
        for (MentionTarget target : scan.targets()) {
            MentionEvent mention = new MentionEvent(senderId, target.id(), text, !target.named(), target.hidden(),
                    cooldowns.ready(senderId, target.id()));
            events.publish(mention);
            if (mention.isCancelled()) {
                continue;
            }
            highlights.put(target.id(), target.spans());
            if (mention.ping()) {
                cooldowns.mark(senderId, target.id(), current.settings().cooldown());
                pings.add(new Ping(target.id(), !target.named()));
            }
        }
        remember(senderId, text, highlights, current.settings());
        if (!pings.isEmpty()) {
            ping(shownName(sender), pings, current.settings());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        deliveries.remove(player);
        cooldowns.forget(player);
    }

    @Override
    public Component message(Player source, Audience viewer, Component message) {
        if (!(viewer instanceof Player player)) {
            return message;
        }
        Delivery delivery = deliveries.get(source.getUniqueId());
        List<MentionSpan> spans = delivery == null ? null : delivery.highlights().get(player.getUniqueId());
        if (spans == null || !delivery.text().equals(plainText.serialize(message))) {
            return message;
        }
        return MentionHighlighter.highlight(message, spans,
                typed -> locale.format(delivery.format(), Placeholder.unparsed("mention", typed)));
    }

    private MentionScan scan(Setup current, Player sender, String text, Set<Audience> viewers) {
        boolean at = text.indexOf('@') >= 0;
        if (text.isBlank() || !at && current.settings().rules().requireAt()) {
            return MentionScan.NONE;
        }
        UUID senderId = sender.getUniqueId();
        List<MentionCandidate> candidates = new ArrayList<>();
        candidates.add(new MentionCandidate(senderId, shownName(sender), false, false));
        Set<UUID> seen = new HashSet<>();
        seen.add(senderId);
        for (Audience viewer : viewers) {
            if (viewer instanceof Player player && seen.add(player.getUniqueId())) {
                candidates.add(new MentionCandidate(player.getUniqueId(), shownName(player),
                        !vanish.canSee(sender, player), preferences.enabled(player.getUniqueId())));
            }
        }
        boolean everyone = at && sender.hasPermission(MentionService.PERMISSION_EVERYONE);
        return current.matcher().scan(text, senderId, candidates, everyone);
    }

    private void remember(UUID sender, String text, Map<UUID, List<MentionSpan>> highlights,
                          MentionSettings settings) {
        if (decoration == null || highlights.isEmpty() || settings.highlight().isEmpty()) {
            deliveries.remove(sender);
            return;
        }
        deliveries.put(sender, new Delivery(text, Map.copyOf(highlights), settings.highlight()));
    }

    private void ping(String senderName, List<Ping> pings, MentionSettings settings) {
        Runnable task = () -> pings.forEach(ping -> deliver(ping, senderName, settings));
        if (plugin.getServer().isPrimaryThread()) {
            task.run();
        } else if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    private void deliver(Ping ping, String senderName, MentionSettings settings) {
        Player target = plugin.getServer().getPlayer(ping.target());
        if (target == null) {
            return;
        }
        settings.sound().ifPresent(sound -> target.playSound(sound, Sound.Emitter.self()));
        if (!settings.actionBar()) {
            return;
        }
        Locale language = PlayerLocales.of(target, profiles);
        String key = ping.everyone() ? ACTION_BAR_EVERYONE : ACTION_BAR;
        if (!locale.raw(key, language).isBlank()) {
            target.sendActionBar(locale.render(key, language, Placeholder.unparsed("player", senderName)));
        }
    }

    private String shownName(Player player) {
        return nicks.shown(player.getUniqueId()).map(NickRegistry.Shown::nick).orElseGet(player::getName);
    }

    private Path file() {
        return plugin.getDataFolder().toPath().resolve(MentionSettings.FILE_NAME);
    }

    private void report(MentionSettings settings) {
        settings.problems().forEach(problem -> plugin.getLogger().warning(MentionSettings.FILE_NAME + ": "
                + problem));
    }

    private record Setup(MentionSettings settings, MentionMatcher matcher) {

        private static Setup of(MentionSettings settings) {
            return new Setup(settings, new MentionMatcher(settings.rules()));
        }
    }

    private record Delivery(String text, Map<UUID, List<MentionSpan>> highlights, String format) {
    }

    private record Ping(UUID target, boolean everyone) {
    }
}
