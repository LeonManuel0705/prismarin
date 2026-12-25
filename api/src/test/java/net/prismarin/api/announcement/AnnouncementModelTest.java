// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.bossbar.BossBar;
import net.prismarin.api.event.Subscription;
import org.junit.jupiter.api.Test;

class AnnouncementModelTest {

    private static Announcement tip() {
        return Announcement.of("tip", "en", "Tip");
    }

    @Test
    void idsLanguagesNamesAndPermissionsAreNormalised() {
        Announcement announcement = new Announcement(" Vote ", Map.of("DE_at", "Servus"), null,
                Arrays.asList(" Lobby-1 ", null, "lobby-1", " "), List.of("BedWars"), " prismarin.vip ", true, null,
                null);

        assertEquals("vote", announcement.id());
        assertEquals(Set.of("de-at"), announcement.languages());
        assertEquals(List.of("lobby-1"), announcement.servers());
        assertEquals(List.of("bedwars"), announcement.groups());
        assertEquals("prismarin.vip", announcement.permission());
        assertEquals(AnnouncementDisplay.CHAT, announcement.display());
        assertEquals(Announcement.BossBarOptions.DEFAULT, announcement.bossBar());
        assertEquals(Announcement.TitleOptions.DEFAULT, announcement.title());
        assertThrows(UnsupportedOperationException.class, () -> announcement.texts().put("en", "Hello"));
        assertThrows(UnsupportedOperationException.class, () -> announcement.servers().add("lobby-2"));
    }

    @Test
    void invalidAnnouncementsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("", "en", "Tip"));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("two words", "en", "Tip"));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("-tip", "en", "Tip"));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("a".repeat(49), "en", "Tip"));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("tip", "english", "Tip"));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("tip", "en", " "));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("tip", "en", null));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("tip", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> tip().withPermission("!"));
        assertThrows(IllegalArgumentException.class, () -> tip().withPermission("prismarin. vip"));
        assertEquals("a".repeat(48), Announcement.of("A".repeat(48), "en", "Tip").id());
    }

    @Test
    void theTextFollowsThePlayerThenTheNetworkLanguageThenTheFirstText() {
        Announcement announcement = Announcement.of("tip", "fr", "Bonjour").withText("de", "Hallo")
                .withText("DE-AT", "Servus").withText("en", "Hello");

        assertEquals("Servus", announcement.text(Locale.forLanguageTag("de-AT"), Locale.ENGLISH));
        assertEquals("Hallo", announcement.text(Locale.forLanguageTag("de-DE"), Locale.ENGLISH));
        assertEquals("Hallo", announcement.text(Locale.GERMAN, Locale.ENGLISH));
        assertEquals("Hello", announcement.text(Locale.forLanguageTag("es"), Locale.ENGLISH));
        assertEquals("Hallo", announcement.text(Locale.ROOT, Locale.GERMAN));
        assertEquals("Bonjour", announcement.text(Locale.forLanguageTag("es"), Locale.ITALIAN));
        assertEquals("Bonjour", announcement.text(null, null));
        assertEquals(List.of("fr", "de", "de-at", "en"), List.copyOf(announcement.languages()));
    }

    @Test
    void aPlayerWithoutRegionGetsARegionalTextOfHisLanguage() {
        Announcement regional = Announcement.of("tip", "pt-br", "Olá").withText("en-us", "Hi")
                .withText("de-de", "Hallo");

        assertEquals("Olá", regional.text(Locale.forLanguageTag("pt"), Locale.ENGLISH));
        assertEquals("Hi", regional.text(Locale.ENGLISH, Locale.GERMAN));
        assertEquals("Hallo", regional.text(Locale.forLanguageTag("de-AT"), Locale.ENGLISH));
        assertEquals("Hallo", regional.text(Locale.forLanguageTag("fr"), Locale.GERMAN));
        assertEquals("Olá", regional.text(Locale.forLanguageTag("fr"), Locale.ITALIAN));
    }

    @Test
    void serversAndGroupsAddUpAndEmptyMeansEverywhere() {
        assertTrue(tip().everywhere());
        assertTrue(tip().covers("bw-1", "bedwars"));
        assertTrue(tip().covers(null, null));

        Announcement targeted = tip().withServers("Lobby-1").withGroups(List.of("bedwars"));

        assertFalse(targeted.everywhere());
        assertTrue(targeted.covers("LOBBY-1", "lobby"));
        assertTrue(targeted.covers("bw-7", " BedWars "));
        assertFalse(targeted.covers("lobby-2", "lobby"));
        assertFalse(targeted.covers(null, null));
        assertEquals(List.of(), tip().withServers((List<String>) null).servers());
    }

    @Test
    void aLeadingExclamationMarkTurnsThePermissionAround() {
        Set<String> vip = Set.of("prismarin.vip");

        assertTrue(tip().permits(permission -> false));
        assertFalse(tip().negated());
        Announcement vipOnly = tip().withPermission("prismarin.vip");
        assertTrue(vipOnly.permits(vip::contains));
        assertFalse(vipOnly.permits(permission -> false));
        Announcement buyVip = tip().withPermission("!prismarin.vip");
        assertTrue(buyVip.negated());
        assertFalse(buyVip.permits(vip::contains));
        assertTrue(buyVip.permits(permission -> false));
    }

    @Test
    void displaysAcceptTheCommonSpellings() {
        assertEquals(Optional.of(AnnouncementDisplay.ACTION_BAR), AnnouncementDisplay.byId("action-bar"));
        assertEquals(Optional.of(AnnouncementDisplay.ACTION_BAR), AnnouncementDisplay.byId("ActionBar"));
        assertEquals(Optional.of(AnnouncementDisplay.BOSS_BAR), AnnouncementDisplay.byId(" boss_bar "));
        assertEquals(Optional.of(AnnouncementDisplay.TITLE), AnnouncementDisplay.byId("TITLE"));
        assertEquals(Optional.of(AnnouncementDisplay.CHAT), AnnouncementDisplay.byId("chat"));
        assertEquals(Optional.empty(), AnnouncementDisplay.byId("hologram"));
        assertEquals(Optional.empty(), AnnouncementDisplay.byId(null));
        assertEquals("boss-bar", AnnouncementDisplay.BOSS_BAR.id());
        assertEquals("rotation", AnnouncementTrigger.ROTATION.id());
    }

    @Test
    void barAndTitleOptionsStayInRange() {
        Announcement.BossBarOptions bar = new Announcement.BossBarOptions(null, null, 900);
        assertEquals(BossBar.Color.BLUE, bar.color());
        assertEquals(BossBar.Overlay.PROGRESS, bar.overlay());
        assertEquals(Announcement.BossBarOptions.MAX_SECONDS, bar.seconds());
        assertEquals(1, new Announcement.BossBarOptions(BossBar.Color.PINK, BossBar.Overlay.NOTCHED_6, 0).seconds());

        Announcement.TitleOptions title = new Announcement.TitleOptions(-5, 90_000, 200);
        assertEquals(0, title.fadeInMillis());
        assertEquals(Announcement.TitleOptions.MAX_MILLIS, title.stayMillis());
        assertEquals(200, title.fadeOutMillis());
    }

    @Test
    void withMethodsReturnChangedCopies() {
        Announcement.BossBarOptions bar = new Announcement.BossBarOptions(BossBar.Color.RED, BossBar.Overlay.NOTCHED_10,
                20);
        Announcement.TitleOptions title = new Announcement.TitleOptions(100, 2_000, 300);
        Announcement original = tip();

        Announcement changed = original.withDisplay(AnnouncementDisplay.BOSS_BAR).withEnabled(false).withBossBar(bar)
                .withTitle(title).withGroups("lobby").withPermission("prismarin.vip");

        assertEquals(AnnouncementDisplay.BOSS_BAR, changed.display());
        assertFalse(changed.enabled());
        assertSame(bar, changed.bossBar());
        assertSame(title, changed.title());
        assertEquals(List.of("lobby"), changed.groups());
        assertEquals("prismarin.vip", changed.permission());
        assertEquals(tip(), original);
        assertTrue(original.enabled());
    }

    @Test
    void resultsOnlyCountReceiversWhenSomethingWasSent() {
        assertTrue(AnnouncementResult.sent(3).sent());
        assertEquals(3, AnnouncementResult.sent(3).receivers());
        assertEquals(0, AnnouncementResult.sent(-2).receivers());
        assertEquals(0, new AnnouncementResult(AnnouncementResult.Status.CANCELLED, 5).receivers());
        assertFalse(AnnouncementResult.of(AnnouncementResult.Status.UNKNOWN).sent());
        assertEquals("no-receivers", AnnouncementResult.Status.NO_RECEIVERS.id());
        assertThrows(NullPointerException.class, () -> new AnnouncementResult(null, 0));
    }

    @Test
    void theSendEventLetsPluginsNarrowTheRecipientsAndAddPlaceholders() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        AnnouncementSendEvent event = new AnnouncementSendEvent(tip(), AnnouncementTrigger.ROTATION,
                List.of(first, second));

        event.recipients().remove(second);
        event.placeholder("event_time", "20:00");
        event.setCancelled(true);

        assertEquals(Set.of(first), event.recipients());
        assertEquals(Map.of("event_time", "20:00"), event.placeholders());
        assertTrue(event.isCancelled());
        assertEquals(AnnouncementTrigger.ROTATION, event.trigger());
        assertThrows(IllegalArgumentException.class, () -> event.placeholder("Event Time", "20:00"));
        assertThrows(NullPointerException.class, () -> event.placeholder("event_time", null));

        AnnouncementSentEvent sent = new AnnouncementSentEvent(tip(), AnnouncementTrigger.COMMAND,
                new ArrayList<>(List.of(first)));
        assertThrows(UnsupportedOperationException.class, () -> sent.recipients().add(second));
        assertThrows(NullPointerException.class, () -> new AnnouncementVisibilityChangedEvent(null, true));
    }

    @Test
    void theHolderOnlyAnswersWhileTheProxyHasRegisteredTheService() {
        AnnouncementService service = new MemoryService();
        AnnouncementApi.register(service);
        assertEquals(Optional.of(service), AnnouncementApi.service());
        AnnouncementApi.unregister();
        assertEquals(Optional.empty(), AnnouncementApi.service());
    }

    @Test
    void toggleFlipsTheStoredChoiceAndAnswersTheNewOne() {
        MemoryService service = new MemoryService();
        UUID player = UUID.randomUUID();

        assertTrue(service.toggle(player).join());
        assertTrue(service.hidden(player).join());
        assertFalse(service.toggle(player).join());
        assertFalse(service.hidden(player).join());
    }

    private static final class MemoryService implements AnnouncementService {

        private final Map<UUID, Boolean> hidden = new HashMap<>();

        @Override
        public List<Announcement> announcements() {
            return List.of();
        }

        @Override
        public Optional<Announcement> announcement(String id) {
            return Optional.empty();
        }

        @Override
        public Subscription register(Announcement announcement) {
            return () -> { };
        }

        @Override
        public CompletableFuture<AnnouncementResult> send(String id) {
            return CompletableFuture.completedFuture(AnnouncementResult.of(AnnouncementResult.Status.UNKNOWN));
        }

        @Override
        public CompletableFuture<AnnouncementResult> send(Announcement announcement) {
            return CompletableFuture.completedFuture(AnnouncementResult.sent(0));
        }

        @Override
        public CompletableFuture<Boolean> hidden(UUID player) {
            return CompletableFuture.completedFuture(hidden.getOrDefault(player, false));
        }

        @Override
        public CompletableFuture<Boolean> setHidden(UUID player, boolean value) {
            Boolean before = hidden.put(player, value);
            return CompletableFuture.completedFuture(before == null ? value : before != value);
        }
    }
}
