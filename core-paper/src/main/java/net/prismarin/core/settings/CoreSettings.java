// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.settings;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.api.settings.PlayerSetting;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.core.api.settings.SettingIcon;
import net.prismarin.core.api.settings.SettingStore;
import net.prismarin.core.api.settings.SettingText;
import net.prismarin.core.api.settings.SettingUnavailableException;
import net.prismarin.core.mention.MentionCommand;
import net.prismarin.core.mention.MentionPreferences;
import net.prismarin.core.network.ArrivalTracker;
import net.prismarin.core.playtime.PaperPlaytime;
import net.prismarin.core.playtime.PlaytimeDuration;
import net.prismarin.core.playtime.PlaytimeSettings;
import net.prismarin.core.remote.PaperProxyLink;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import net.prismarin.shared.network.AnnouncementCalls;
import org.bukkit.Material;
import org.bukkit.entity.Player;

@Singleton
public final class CoreSettings {

    public static final String MENTIONS = "mentions";
    public static final String ANNOUNCEMENTS = "announcements";
    public static final String BREAKS = PlaytimeService.SETTING_BREAKS;
    public static final String KICK = PlaytimeService.SETTING_KICK;
    public static final List<String> KEYS = List.of(MENTIONS, ANNOUNCEMENTS, BREAKS, KICK);

    private final PaperPlayerSettings settings;
    private final ModuleState modules;
    private final Provider<MentionPreferences> mentions;
    private final ArrivalTracker arrivals;
    private final Provider<PaperProxyLink> link;
    private final Provider<PaperPlaytime> playtime;
    private final List<Subscription> registered = new ArrayList<>();

    @Inject
    public CoreSettings(PaperPlayerSettings settings, ModuleState modules, Provider<MentionPreferences> mentions,
                        ArrivalTracker arrivals, Provider<PaperProxyLink> link, Provider<PaperPlaytime> playtime) {
        this.settings = settings;
        this.modules = modules;
        this.mentions = mentions;
        this.arrivals = arrivals;
        this.link = link;
        this.playtime = playtime;
    }

    public synchronized void register() {
        if (!registered.isEmpty()) {
            return;
        }
        if (modules.enabled(CoreModules.MENTIONS)) {
            registered.add(settings.register(mentions(mentions.get())));
        }
        registered.add(settings.register(announcements(new AnnouncementCalls(link.get()))));
        if (modules.enabled(CoreModules.PLAYTIME)) {
            PaperPlaytime service = playtime.get();
            if (service.running()) {
                registered.add(settings.register(breaks(service)));
                registered.add(settings.register(kick(service)));
            }
        }
    }

    public synchronized void unregister() {
        registered.forEach(Subscription::unsubscribe);
        registered.clear();
    }

    private static PlayerSetting mentions(MentionPreferences preferences) {
        return PlayerSetting.builder(MENTIONS)
                .group(PlayerSettingsService.GROUP_CHAT)
                .order(0)
                .icon(SettingIcon.of(Material.NAME_TAG, Map.of(PlayerSetting.OFF, Material.GRAY_DYE)))
                .options(PlayerSetting.ON_OFF)
                .defaultOption(PlayerSetting.ON)
                .permission(MentionCommand.PERMISSION)
                .store(SettingStore.of(
                        player -> Optional.of(preferences.enabled(player.getUniqueId())
                                ? PlayerSetting.ON : PlayerSetting.OFF),
                        (player, option) -> preferences.setEnabled(player.getUniqueId(),
                                PlayerSetting.ON.equals(option))))
                .build();
    }

    private PlayerSetting announcements(AnnouncementCalls calls) {
        return PlayerSetting.builder(ANNOUNCEMENTS)
                .group(PlayerSettingsService.GROUP_CHAT)
                .order(10)
                .icon(SettingIcon.of(Material.OAK_SIGN, Map.of(PlayerSetting.OFF, Material.GRAY_DYE)))
                .options(PlayerSetting.ON_OFF)
                .defaultOption(PlayerSetting.ON)
                .visibleWhen(player -> arrivals.throughProxy(player.getUniqueId()))
                .store(new SettingStore() {
                    @Override
                    public CompletableFuture<Optional<String>> load(Player player) {
                        UUID uuid = player.getUniqueId();
                        if (!arrivals.throughProxy(uuid)) {
                            return CompletableFuture.failedFuture(new SettingUnavailableException(
                                    "no PRISMARIN proxy in front of " + player.getName()));
                        }
                        return calls.choice(uuid).thenApply(choice -> Optional.of(option(allowed(choice))));
                    }

                    @Override
                    public CompletableFuture<Void> save(Player player, String option) {
                        return calls.choose(player.getUniqueId(), PlayerSetting.OFF.equals(option))
                                .thenApply(choice -> {
                                    allowed(choice);
                                    return null;
                                });
                    }
                })
                .build();
    }

    private static PlayerSetting breaks(PaperPlaytime playtime) {
        return PlayerSetting.builder(BREAKS)
                .group(PlayerSettingsService.GROUP_GAME)
                .order(0)
                .icon(SettingIcon.of(Material.CLOCK, Map.of(PlayerSetting.OFF, Material.GRAY_DYE)))
                .options(PlayerSetting.ON_OFF)
                .defaultOption(PlayerSetting.ON)
                .visibleWhen(player -> playtime.running() && playtime.settings().breaks().enabled()
                        && !playtime.settings().breaks().reminders().isEmpty())
                .store(SettingStore.of(
                        player -> Optional.of(playtime.breakReminders(player.getUniqueId())
                                ? PlayerSetting.ON : PlayerSetting.OFF),
                        (player, option) -> playtime.setBreakReminders(player.getUniqueId(),
                                PlayerSetting.ON.equals(option))))
                .build();
    }

    private static PlayerSetting kick(PaperPlaytime playtime) {
        return PlayerSetting.builder(KICK)
                .group(PlayerSettingsService.GROUP_GAME)
                .order(10)
                .icon(SettingIcon.of(Material.RED_BED, Map.of(PlayerSetting.OFF, Material.GRAY_DYE)))
                .options(player -> kickOptions(playtime))
                .defaultOption(PlayerSetting.OFF)
                .label((viewer, locale, option, texts) -> {
                    OptionalInt minutes = minutes(option);
                    return minutes.isEmpty() ? PlayerSetting.DEFAULT_LABEL.render(viewer, locale, option, texts)
                            : texts.render("settings.entry.playtime-kick.value", locale, Placeholder.component("time",
                            PlaytimeDuration.render(texts, minutes.getAsInt() * 60L, locale)));
                })
                .description(kickLine(playtime, ""), kickLine(playtime, "-2"), kickLine(playtime, "-3"))
                .visibleWhen(player -> playtime.running() && playtime.settings().kick().offered())
                .store(SettingStore.of(
                        player -> Optional.of(playtime.kickAfter(player.getUniqueId()).stream()
                                .mapToObj(Integer::toString).findFirst().orElse(PlayerSetting.OFF)),
                        (player, option) -> playtime.setKickAfter(player.getUniqueId(), minutes(option))))
                .build();
    }

    private static SettingText kickLine(PaperPlaytime playtime, String suffix) {
        return (viewer, locale, texts) -> texts.render("settings.entry.playtime-kick."
                        + (playtime.settings().kick().counts() == PlaytimeSettings.Basis.TODAY ? "lore-today" : "lore")
                        + suffix, locale,
                Placeholder.component("pause", PlaytimeDuration.render(texts,
                        playtime.settings().breaks().pauseMinutes() * 60L, locale)));
    }

    static List<String> kickOptions(PaperPlaytime playtime) {
        List<String> options = new ArrayList<>();
        options.add(PlayerSetting.OFF);
        playtime.kickOptions().forEach(minutes -> options.add(Integer.toString(minutes)));
        return options;
    }

    static OptionalInt minutes(String option) {
        if (option == null || !option.matches("\\d{1,5}")) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(Integer.parseInt(option));
    }

    private static AnnouncementEndpoint.Choice allowed(AnnouncementEndpoint.Choice choice) {
        if (!choice.allowed()) {
            throw new SettingUnavailableException("the proxy does not let this player switch announcements");
        }
        return choice;
    }

    private static String option(AnnouncementEndpoint.Choice choice) {
        return choice.hidden() ? PlayerSetting.OFF : PlayerSetting.ON;
    }
}
