package net.prismarin.core.settings;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.event.Subscription;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.api.settings.PlayerSetting;
import net.prismarin.core.api.settings.PlayerSettingsService;
import net.prismarin.core.api.settings.SettingIcon;
import net.prismarin.core.api.settings.SettingStore;
import net.prismarin.core.api.settings.SettingUnavailableException;
import net.prismarin.core.mention.MentionCommand;
import net.prismarin.core.mention.MentionPreferences;
import net.prismarin.core.network.ArrivalTracker;
import net.prismarin.core.remote.PaperProxyLink;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import net.prismarin.shared.network.AnnouncementCalls;
import org.bukkit.Material;
import org.bukkit.entity.Player;

@Singleton
public final class CoreSettings {

    public static final String MENTIONS = "mentions";
    public static final String ANNOUNCEMENTS = "announcements";
    public static final List<String> KEYS = List.of(MENTIONS, ANNOUNCEMENTS);

    private final PaperPlayerSettings settings;
    private final ModuleState modules;
    private final Provider<MentionPreferences> mentions;
    private final ArrivalTracker arrivals;
    private final Provider<PaperProxyLink> link;
    private final List<Subscription> registered = new ArrayList<>();

    @Inject
    public CoreSettings(PaperPlayerSettings settings, ModuleState modules, Provider<MentionPreferences> mentions,
                        ArrivalTracker arrivals, Provider<PaperProxyLink> link) {
        this.settings = settings;
        this.modules = modules;
        this.mentions = mentions;
        this.arrivals = arrivals;
        this.link = link;
    }

    public synchronized void register() {
        if (!registered.isEmpty()) {
            return;
        }
        if (modules.enabled(CoreModules.MENTIONS)) {
            registered.add(settings.register(mentions(mentions.get())));
        }
        registered.add(settings.register(announcements(new AnnouncementCalls(link.get()))));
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
