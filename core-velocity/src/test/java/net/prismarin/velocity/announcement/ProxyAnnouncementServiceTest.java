// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.scheduler.ScheduledTask;
import com.velocitypowered.api.scheduler.Scheduler;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementDisplay;
import net.prismarin.api.announcement.AnnouncementResult;
import net.prismarin.api.announcement.AnnouncementSendEvent;
import net.prismarin.api.announcement.AnnouncementSentEvent;
import net.prismarin.api.announcement.AnnouncementService;
import net.prismarin.api.announcement.AnnouncementTrigger;
import net.prismarin.api.announcement.AnnouncementVisibilityChangedEvent;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import net.prismarin.api.server.NetworkConnector;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.announcement.AnnouncementEndpoint;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.NetworkEvents;
import net.prismarin.shared.text.TextFormatter;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.slf4j.helpers.NOPLogger;

class ProxyAnnouncementServiceTest {

    private static final UUID LEA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BEN = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID MAX = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final UUID NEO = UUID.fromString("00000000-0000-0000-0000-00000000000d");
    private static final AnnouncementSettings.Toggle OPEN = new AnnouncementSettings.Toggle(true, "");

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player lea = mock(Player.class);
    private final Player ben = mock(Player.class);
    private final Player max = mock(Player.class);
    private final Player neo = mock(Player.class);
    private final ServerDirectory directory = mock(ServerDirectory.class);
    private final ProfileService profiles = mock(ProfileService.class);
    private final Map<UUID, Set<String>> permissions = new ConcurrentHashMap<>();
    private final SimpleEventBus events = new SimpleEventBus();
    private final List<AnnouncementSendEvent> sends = new ArrayList<>();
    private final List<AnnouncementSentEvent> sent = new ArrayList<>();
    private final PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
    private AdminContext context;
    private AnnouncementPreferences preferences;
    private VanishRegistry vanish;

    @TempDir
    Path folder;

    private static final class Texts implements LocaleService {

        private final TextFormatter formatter = BrandingTags.formatter(Branding.DEFAULT);

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return formatter.format(text, resolvers);
        }
    }

    @BeforeEach
    void setUp() {
        player(lea, LEA, "Lea", "lobby-1");
        player(ben, BEN, "Ben", "bw-1");
        player(max, MAX, "Max", "lobby-1");
        player(neo, NEO, "Neo", null);
        locales.update(LEA, "de", "lobby-1");
        locales.update(BEN, "en", "bw-1");
        locales.update(MAX, "en", "lobby-1");
        when(proxy.getAllPlayers()).thenReturn(List.of(lea, ben, max, neo));
        when(proxy.getPlayerCount()).thenReturn(1_234);
        when(directory.byName("lobby-1")).thenReturn(Optional.of(new NetworkServer("lobby-1", "Lobby 1", "localhost",
                25566, NetworkServer.GROUP_LOBBY, Map.of())));
        when(directory.byName("bw-1")).thenReturn(Optional.of(new NetworkServer("bw-1", "BedWars 1", "localhost",
                25567, "bedwars", Map.of())));
        PlayerProfile hider = PlayerProfile.create(MAX, "Max", "en");
        hider.getSettings().put(AnnouncementService.SETTING_HIDDEN, "true");
        when(profiles.find(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(profiles.find(MAX)).thenReturn(CompletableFuture.completedFuture(Optional.of(hider)));
        VanishRegistry vanish = new VanishRegistry();
        this.vanish = vanish;
        context = new AdminContext(proxy, null, new ProxyMessages(new Texts(), Locale.ENGLISH, locales), vanish,
                new ModerationChannel(vanish, locales), mock(NetworkConnector.class), directory, null, null);
        preferences = new AnnouncementPreferences(profiles, events, "en", uuid -> Optional.empty(), (uuid, change) -> { },
                Runnable::run, NOPLogger.NOP_LOGGER);
        for (UUID uuid : List.of(LEA, BEN, MAX, NEO)) {
            preferences.joined(uuid);
        }
        events.subscribe(AnnouncementSendEvent.class, sends::add);
        events.subscribe(AnnouncementSentEvent.class, sent::add);
    }

    private void player(Player player, UUID uuid, String name, String server) {
        permissions.put(uuid, Set.of());
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn(name);
        when(player.isActive()).thenReturn(true);
        when(player.hasPermission(anyString())).thenAnswer(call -> permissions.get(uuid).contains(call.getArgument(0)));
        if (server == null) {
            when(player.getCurrentServer()).thenReturn(Optional.empty());
        } else {
            ServerConnection connection = mock(ServerConnection.class);
            when(connection.getServerInfo()).thenReturn(new ServerInfo(server,
                    InetSocketAddress.createUnresolved("localhost", 25565)));
            when(player.getCurrentServer()).thenReturn(Optional.of(connection));
        }
        when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
    }

    private ProxyAnnouncementService service(AnnouncementSettings.Toggle toggle, int minPlayers,
                                             Announcement... announcements) {
        AnnouncementSettings settings = new AnnouncementSettings(300, AnnouncementSettings.Order.SEQUENTIAL,
                minPlayers, toggle, List.of("announcements"), List.of(announcements), List.of());
        return new ProxyAnnouncementService(new Object(), context, events, preferences, settings,
                Path.of(AnnouncementSettings.FILE_NAME), "en", new Random(1), NOPLogger.NOP_LOGGER);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static String lastMessage(Player player) {
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(player, atLeastOnce()).sendMessage(message.capture());
        return plain(message.getValue());
    }

    private List<UUID> recipients(ProxyAnnouncementService service, String id) {
        sent.clear();
        service.sendNow(id, AnnouncementTrigger.COMMAND);
        return sent.isEmpty() ? List.of() : sent.getLast().recipients();
    }

    @Test
    void everyPlayerGetsTheTextInHisLanguageWithHisPlaceholders() {
        Announcement welcome = Announcement.of("welcome", "de", "Hallo %player% auf %server_display%, %online% online")
                .withText("en", "Hello %player% on %server_display%, %online% online at %brand%");
        ProxyAnnouncementService service = service(OPEN, 0, welcome);

        AnnouncementResult result = service.sendNow("welcome", AnnouncementTrigger.COMMAND);

        assertEquals(AnnouncementResult.sent(2), result);
        assertEquals("Hallo Lea auf Lobby 1, 1.234 online", lastMessage(lea));
        assertEquals("Hello Ben on BedWars 1, 1,234 online at PRISMARIN", lastMessage(ben));
        verify(max, never()).sendMessage(any(Component.class));
        verify(neo, never()).sendMessage(any(Component.class));
        assertEquals(List.of(LEA, BEN), List.copyOf(sends.getFirst().recipients()));
        assertEquals(AnnouncementTrigger.COMMAND, sends.getFirst().trigger());
        assertEquals(List.of(new AnnouncementSentEvent(welcome, AnnouncementTrigger.COMMAND, List.of(LEA, BEN))), sent);
    }

    @Test
    void aCancelledSendReachesNobody() {
        events.subscribe(AnnouncementSendEvent.class, event -> event.setCancelled(true));
        ProxyAnnouncementService service = service(OPEN, 0, Announcement.of("tip", "en", "Tip"));

        assertEquals(AnnouncementResult.of(AnnouncementResult.Status.CANCELLED),
                service.sendNow("tip", AnnouncementTrigger.COMMAND));
        verify(lea, never()).sendMessage(any(Component.class));
        verify(ben, never()).sendMessage(any(Component.class));
        assertTrue(sent.isEmpty());
    }

    @Test
    void pluginsNarrowTheRecipientsAndAddPlaceholdersButKeepTheBuiltInOnes() {
        events.subscribe(AnnouncementSendEvent.class, event -> {
            event.recipients().remove(BEN);
            event.recipients().add(UUID.randomUUID());
            event.placeholder("event_time", "20:00");
            event.placeholder("player", "Somebody");
        });
        ProxyAnnouncementService service = service(OPEN, 0);

        AnnouncementResult result = service.send(Announcement.of("tournament", "en",
                "Tournament at %event_time% for %player%")).join();

        assertEquals(AnnouncementResult.sent(1), result);
        assertEquals("Tournament at 20:00 for Lea", lastMessage(lea));
        verify(ben, never()).sendMessage(any(Component.class));
        assertEquals(AnnouncementTrigger.API, sends.getFirst().trigger());
        assertEquals(List.of(LEA), sent.getFirst().recipients());
    }

    @Test
    void unknownIdsAndAnnouncementsForNobodyAreReported() {
        ProxyAnnouncementService service = service(OPEN, 0, Announcement.of("skywars", "en", "Skywars")
                .withGroups("skywars"));

        assertEquals(AnnouncementResult.of(AnnouncementResult.Status.UNKNOWN),
                service.sendNow("nope", AnnouncementTrigger.COMMAND));
        assertEquals(AnnouncementResult.of(AnnouncementResult.Status.UNKNOWN), service.send("nope").join());
        assertEquals(AnnouncementResult.of(AnnouncementResult.Status.NO_RECEIVERS),
                service.sendNow("SkyWars", AnnouncementTrigger.COMMAND));
        assertTrue(sends.isEmpty());
    }

    @Test
    void theRotationSkipsAnnouncementsWithoutReceiversAndWaitsForEnoughPlayers() {
        Announcement skywars = Announcement.of("skywars", "en", "Skywars").withGroups("skywars");
        Announcement lobby = Announcement.of("lobby", "en", "Lobby").withGroups("lobby");
        Announcement off = Announcement.of("off", "en", "Off").withEnabled(false);

        service(OPEN, 2_000, skywars, lobby, off).tick();
        assertTrue(sends.isEmpty());

        ProxyAnnouncementService service = service(OPEN, 0, skywars, lobby, off);
        service.tick();
        service.tick();

        assertEquals("Lobby", lastMessage(lea));
        verify(ben, never()).sendMessage(any(Component.class));
        assertEquals(List.of("lobby", "lobby"), sent.stream().map(event -> event.announcement().id()).toList());
        assertEquals(AnnouncementTrigger.ROTATION, sends.getFirst().trigger());
        assertEquals(List.of(LEA), sent.getFirst().recipients());
    }

    @Test
    void hidingOnlyCountsWhileTheToggleIsAllowed() {
        Announcement tip = Announcement.of("tip", "en", "Tip").withServers("lobby-1");

        assertEquals(List.of(LEA), recipients(service(OPEN, 0, tip), "tip"));
        assertEquals(List.of(LEA, MAX), recipients(service(new AnnouncementSettings.Toggle(false, ""), 0, tip), "tip"));
        AnnouncementSettings.Toggle premium = new AnnouncementSettings.Toggle(true, "prismarin.premium");
        assertEquals(List.of(LEA, MAX), recipients(service(premium, 0, tip), "tip"));
        permissions.put(MAX, Set.of("prismarin.premium"));
        assertEquals(List.of(LEA), recipients(service(premium, 0, tip), "tip"));
    }

    @Test
    void backendsReadAndChangeTheChoiceOnlyWhileTheToggleAllowsIt() {
        PlayerProfile profile = PlayerProfile.create(LEA, "Lea", "de");
        when(profiles.modify(any(), any())).thenAnswer(call -> {
            Consumer<PlayerProfile> action = call.getArgument(1);
            action.accept(profile);
            return CompletableFuture.completedFuture(profile);
        });
        List<AnnouncementVisibilityChangedEvent> changes = new ArrayList<>();
        events.subscribe(AnnouncementVisibilityChangedEvent.class, changes::add);
        ProxyAnnouncementService open = service(OPEN, 0);

        assertEquals(new AnnouncementEndpoint.Choice(true, false), open.choice(LEA).join());
        assertEquals(new AnnouncementEndpoint.Choice(true, true), open.choice(MAX).join());
        assertEquals(new AnnouncementEndpoint.Choice(true, true), open.choose(LEA, true).join());
        assertTrue(preferences.hides(LEA));
        assertEquals("true", profile.getSettings().get(AnnouncementService.SETTING_HIDDEN));
        assertEquals(List.of(new AnnouncementVisibilityChangedEvent(LEA, true)), changes);
        assertEquals(AnnouncementEndpoint.Choice.UNAVAILABLE, open.choice(UUID.randomUUID()).join());

        AnnouncementSettings.Toggle premium = new AnnouncementSettings.Toggle(true, "prismarin.premium");
        ProxyAnnouncementService locked = service(premium, 0);
        assertEquals(AnnouncementEndpoint.Choice.UNAVAILABLE, locked.choice(LEA).join());
        assertEquals(AnnouncementEndpoint.Choice.UNAVAILABLE, locked.choose(LEA, false).join());
        assertTrue(preferences.hides(LEA));
        assertEquals(AnnouncementEndpoint.Choice.UNAVAILABLE,
                service(new AnnouncementSettings.Toggle(false, ""), 0).choice(LEA).join());
        permissions.put(LEA, Set.of("prismarin.premium"));
        assertEquals(new AnnouncementEndpoint.Choice(true, false), locked.choose(LEA, false).join());
        assertFalse(preferences.hides(LEA));
    }

    @Test
    void negatedPermissionsReachOnlyPlayersWithoutThePermission() {
        permissions.put(BEN, Set.of("prismarin.premium"));
        Announcement buy = Announcement.of("buy", "en", "Buy premium").withPermission("!prismarin.premium");
        Announcement thanks = Announcement.of("thanks", "en", "Thanks").withPermission("prismarin.premium");
        ProxyAnnouncementService service = service(OPEN, 0, buy, thanks);

        assertEquals(List.of(LEA), recipients(service, "buy"));
        assertEquals(List.of(BEN), recipients(service, "thanks"));
    }

    @Test
    void pluginAnnouncementsRotateAndCanBeSentThroughTheApi() {
        ProxyAnnouncementService service = service(OPEN, 0);
        Subscription registration = service.register(Announcement.of("plugin-tip", "en", "Plugin tip")
                .withGroups("bedwars"));

        assertEquals(List.of("plugin-tip"), service.announcements().stream().map(Announcement::id).toList());
        assertEquals(AnnouncementResult.sent(1), service.send("plugin-tip").join());
        assertEquals("Plugin tip", lastMessage(ben));
        assertTrue(service.fromPlugin("plugin-tip"));
        service.tick();
        assertEquals(2, sent.size());
        registration.unsubscribe();
        assertTrue(service.announcement("plugin-tip").isEmpty());
    }

    @Test
    void actionBarsAndTitlesUseTheirOwnPlace() {
        Announcement bar = Announcement.of("bar", "en", "Action\nfor %player%")
                .withDisplay(AnnouncementDisplay.ACTION_BAR).withServers("bw-1");
        Announcement title = Announcement.of("title", "en", "<gold>Big news</gold><newline>for %player%")
                .withDisplay(AnnouncementDisplay.TITLE).withServers("bw-1")
                .withTitle(new Announcement.TitleOptions(100, 2_000, 300));
        ProxyAnnouncementService service = service(OPEN, 0, bar, title);

        service.sendNow("bar", AnnouncementTrigger.COMMAND);
        service.sendNow("title", AnnouncementTrigger.COMMAND);

        ArgumentCaptor<Component> action = ArgumentCaptor.forClass(Component.class);
        verify(ben).sendActionBar(action.capture());
        assertEquals("Action for Ben", plain(action.getValue()));
        ArgumentCaptor<Title> shown = ArgumentCaptor.forClass(Title.class);
        verify(ben).showTitle(shown.capture());
        assertEquals("Big news", plain(shown.getValue().title()));
        assertEquals("for Ben", plain(shown.getValue().subtitle()));
        assertEquals(Duration.ofMillis(2_000), shown.getValue().times().stay());
        assertEquals(Duration.ofMillis(100), shown.getValue().times().fadeIn());
        verify(ben, never()).sendMessage(any(Component.class));
    }

    @Test
    void bossBarsDrainAndDisappearAfterTheirSeconds() {
        Scheduler scheduler = mock(Scheduler.class);
        Scheduler.TaskBuilder builder = mock(Scheduler.TaskBuilder.class, RETURNS_SELF);
        List<Consumer<ScheduledTask>> countdowns = new ArrayList<>();
        when(proxy.getScheduler()).thenReturn(scheduler);
        when(scheduler.buildTask(any(), any(Consumer.class))).thenAnswer(call -> {
            countdowns.add(call.getArgument(1));
            return builder;
        });
        Announcement announcement = Announcement.of("bar", "en", "Boss for %player%")
                .withDisplay(AnnouncementDisplay.BOSS_BAR).withServers("bw-1")
                .withBossBar(new Announcement.BossBarOptions(BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10, 3));
        ProxyAnnouncementService service = service(OPEN, 0, announcement);

        service.sendNow("bar", AnnouncementTrigger.COMMAND);

        ArgumentCaptor<BossBar> shown = ArgumentCaptor.forClass(BossBar.class);
        verify(ben).showBossBar(shown.capture());
        BossBar bar = shown.getValue();
        assertEquals("Boss for Ben", plain(bar.name()));
        assertEquals(BossBar.Color.PURPLE, bar.color());
        assertEquals(BossBar.Overlay.NOTCHED_10, bar.overlay());
        assertEquals(1F, bar.progress());
        ScheduledTask task = mock(ScheduledTask.class);
        Consumer<ScheduledTask> countdown = countdowns.getFirst();
        countdown.accept(task);
        assertEquals(2F / 3F, bar.progress(), 0.001F);
        countdown.accept(task);
        assertEquals(1F / 3F, bar.progress(), 0.001F);
        verify(ben, never()).hideBossBar(any());
        countdown.accept(task);
        verify(ben).hideBossBar(bar);
        verify(task).cancel();
    }

    @Test
    void aNewBossBarReplacesTheOneStillShown() {
        Scheduler scheduler = mock(Scheduler.class);
        when(proxy.getScheduler()).thenReturn(scheduler);
        when(scheduler.buildTask(any(), any(Consumer.class))).thenReturn(mock(Scheduler.TaskBuilder.class,
                RETURNS_SELF));
        Announcement announcement = Announcement.of("bar", "en", "Boss").withDisplay(AnnouncementDisplay.BOSS_BAR)
                .withServers("bw-1");
        ProxyAnnouncementService service = service(OPEN, 0, announcement);

        service.sendNow("bar", AnnouncementTrigger.COMMAND);
        service.sendNow("bar", AnnouncementTrigger.COMMAND);

        ArgumentCaptor<BossBar> shown = ArgumentCaptor.forClass(BossBar.class);
        verify(ben, times(2)).showBossBar(shown.capture());
        verify(ben).hideBossBar(shown.getAllValues().getFirst());
        service.stop();
        verify(ben).hideBossBar(shown.getAllValues().getLast());
    }

    @Test
    void placeholdersOfPluginsCannotReplaceTagsOrBuiltInPlaceholders() {
        events.subscribe(AnnouncementSendEvent.class, event -> {
            event.placeholder("color", "red");
            event.placeholder("brand", "Fake");
            event.placeholder("online", "0");
            event.placeholder("team", "Blue");
        });
        ProxyAnnouncementService service = service(OPEN, 0, Announcement.of("tip", "en",
                "<color:#22D3EE>%brand%</color> %online% %team%").withServers("bw-1"));

        service.sendNow("tip", AnnouncementTrigger.COMMAND);

        assertEquals("PRISMARIN 1,234 Blue", lastMessage(ben));
        assertTrue(AnnouncementBroadcaster.reserved("newline"));
        assertTrue(AnnouncementBroadcaster.reserved("brand_prefix"));
        assertTrue(AnnouncementBroadcaster.reserved("player"));
        assertFalse(AnnouncementBroadcaster.reserved("team"));
    }

    @Test
    void vanishedStaffDoNotCountAsOnline() {
        ProxyAnnouncementService service = service(OPEN, 0);
        assertEquals(1_234, service.online());

        vanish.update(MAX, true, 1);
        assertEquals(1_233, service.online());
        when(proxy.getPlayerCount()).thenReturn(0);
        assertEquals(0, service.online());
    }

    @Test
    void aReloadOnlyRestartsTheRotationWhenTheIntervalChanged() throws IOException {
        Scheduler scheduler = mock(Scheduler.class);
        Scheduler.TaskBuilder builder = mock(Scheduler.TaskBuilder.class, RETURNS_SELF);
        ScheduledTask task = mock(ScheduledTask.class);
        when(builder.schedule()).thenReturn(task);
        when(proxy.getScheduler()).thenReturn(scheduler);
        when(scheduler.buildTask(any(), any(Runnable.class))).thenReturn(builder);
        Path file = folder.resolve(AnnouncementSettings.FILE_NAME);
        Files.writeString(file, "interval-seconds: 300\nannouncements:\n  tip:\n    text: \"Tip\"\n",
                StandardCharsets.UTF_8);
        ProxyAnnouncementService service = new ProxyAnnouncementService(new Object(), context, events, preferences,
                AnnouncementSettings.load(file, "en"), file, "en", new Random(1), NOPLogger.NOP_LOGGER);
        service.start();

        service.reload();
        verify(scheduler, times(1)).buildTask(any(), any(Runnable.class));
        verify(task, never()).cancel();
        Files.writeString(file, "interval-seconds: 60\nannouncements:\n  tip:\n    text: \"Tip\"\n  news:\n"
                + "    text: \"News\"\n", StandardCharsets.UTF_8);
        AnnouncementSettings fresh = service.reload();

        assertEquals(60, fresh.intervalSeconds());
        verify(task).cancel();
        verify(scheduler, times(2)).buildTask(any(), any(Runnable.class));
        verify(builder).repeat(60L, TimeUnit.SECONDS);
        assertEquals(List.of("tip", "news"), service.announcements().stream().map(Announcement::id).toList());
        service.stop();
        verify(task, times(2)).cancel();
    }

    @Test
    void theChangeTravelsAsTheNetworkEventABackendReads() {
        ProfileSettingChangedEvent change = AnnouncementPreferences.change(LEA, true);

        JsonObject message = AnnouncementModule.message(change).orElseThrow();

        assertEquals(NetworkCalls.EVENT, message.get("type").getAsString());
        assertEquals(LEA.toString(), message.get("uuid").getAsString());
        assertEquals(NetworkEvents.PROFILE_SETTING, message.get("event").getAsString());
        assertEquals(Optional.of(change), NetworkEvents.decode(JsonParser.parseString(message.toString())
                .getAsJsonObject()));
    }

    @Test
    void titleLinesAndBarProgressAreSplitAndCountedCorrectly() {
        assertEquals(List.of("Title", "Sub"), List.of(AnnouncementBroadcaster.titleLines("Title<newline>Sub")));
        assertEquals(List.of("Title", "Sub<newline>more"),
                List.of(AnnouncementBroadcaster.titleLines("Title\nSub<newline>more")));
        assertEquals(List.of("A", "B"), List.of(AnnouncementBroadcaster.titleLines("A<BR>B")));
        assertEquals(List.of("Only", ""), List.of(AnnouncementBroadcaster.titleLines("Only")));
        assertEquals("one two three", AnnouncementBroadcaster.oneLine("one\ntwo<newline>three"));
        assertEquals(1F, AnnouncementBroadcaster.progress(0, 10));
        assertEquals(0.5F, AnnouncementBroadcaster.progress(5, 10));
        assertEquals(0F, AnnouncementBroadcaster.progress(12, 10));
        assertEquals(0F, AnnouncementBroadcaster.progress(1, 0));
    }
}
