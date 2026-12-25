// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.prismarin.api.announcement.AnnouncementService;
import net.prismarin.api.announcement.AnnouncementVisibilityChangedEvent;
import net.prismarin.api.event.PrismarinEvent;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.profile.ProfileServiceImpl;
import net.prismarin.shared.storage.JsonFileProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class AnnouncementPreferencesTest {

    @TempDir
    Path directory;

    private final UUID player = UUID.randomUUID();
    private final Map<UUID, String> online = new ConcurrentHashMap<>();
    private final List<ProfileSettingChangedEvent> relayed = new CopyOnWriteArrayList<>();
    private final List<PrismarinEvent> published = new CopyOnWriteArrayList<>();
    private ExecutorService executor;
    private JsonFileProfileRepository repository;
    private SimpleEventBus events;
    private AnnouncementPreferences preferences;

    @BeforeEach
    void setUp() {
        executor = Executors.newVirtualThreadPerTaskExecutor();
        repository = new JsonFileProfileRepository(directory);
        events = new SimpleEventBus();
        events.subscribe(AnnouncementVisibilityChangedEvent.class, published::add);
        events.subscribe(ProfileSettingChangedEvent.class, published::add);
        preferences = preferences(new ProfileServiceImpl(repository, "de", executor, events),
                (uuid, change) -> relayed.add(change));
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    private AnnouncementPreferences preferences(ProfileService profiles, AnnouncementPreferences.Relay relay) {
        return new AnnouncementPreferences(profiles, events, "de", uuid -> Optional.ofNullable(online.get(uuid)),
                relay, executor, NOPLogger.NOP_LOGGER);
    }

    private void login() {
        online.put(player, "Leon");
        preferences.joined(player);
        preferences.hidden(player).join();
    }

    private PlayerProfile stored() {
        return repository.find(player).orElseThrow();
    }

    @Test
    void theStoredChoiceIsReadOnLoginAndForgottenOnLogout() {
        PlayerProfile profile = PlayerProfile.create(player, "Leon", "de");
        profile.getSettings().put(AnnouncementService.SETTING_HIDDEN, "true");
        repository.save(profile);

        login();

        assertTrue(preferences.hides(player));
        preferences.left(player);
        assertFalse(preferences.hides(player));
        assertTrue(preferences.hidden(player).join());
    }

    @Test
    void aChoiceIsStoredInTheProfileAndSentToTheServerOfThePlayer() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        login();

        assertTrue(preferences.setHidden(player, true).join());

        assertTrue(preferences.hides(player));
        assertEquals("true", stored().getSettings().get(AnnouncementService.SETTING_HIDDEN));
        ProfileSettingChangedEvent hidden = AnnouncementPreferences.change(player, true);
        assertEquals(List.of(hidden), relayed);
        assertEquals(List.of(new AnnouncementVisibilityChangedEvent(player, true), hidden), published);

        assertFalse(preferences.setHidden(player, true).join());
        assertEquals(2, published.size());
        assertTrue(preferences.setHidden(player, false).join());
        assertFalse(preferences.hides(player));
        assertFalse(stored().getSettings().containsKey(AnnouncementService.SETTING_HIDDEN));
        assertEquals(new AnnouncementVisibilityChangedEvent(player, false), published.get(2));
        assertTrue(AnnouncementPreferences.change(player, false).removed());
    }

    @Test
    void theChoiceOfThisSessionFollowsThePlayerToEveryServer() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        login();

        preferences.resync(player);
        assertTrue(relayed.isEmpty());
        preferences.setHidden(player, true).join();
        preferences.resync(player);
        assertEquals(List.of(AnnouncementPreferences.change(player, true), AnnouncementPreferences.change(player, true)),
                relayed);
        preferences.left(player);
        preferences.resync(player);
        assertEquals(2, relayed.size());
    }

    @Test
    void aPlayerWithoutStoredProfileGetsOne() {
        login();

        assertTrue(preferences.setHidden(player, true).join());

        PlayerProfile created = stored();
        assertEquals("Leon", created.getName());
        assertEquals("de", created.getLocale());
        assertTrue(AnnouncementPreferences.hidden(created));
    }

    @Test
    void offlinePlayersAreChangedInTheirProfileOnly() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));

        assertFalse(preferences.hidden(player).join());
        assertTrue(preferences.setHidden(player, true).join());

        assertTrue(preferences.hidden(player).join());
        assertTrue(AnnouncementPreferences.hidden(stored()));
        assertTrue(relayed.isEmpty());
        assertEquals(2, published.size());
        assertFalse(preferences.setHidden(player, true).join());
        assertEquals(2, published.size());
        CompletionException unknown = assertThrows(CompletionException.class,
                () -> preferences.setHidden(UUID.randomUUID(), true).join());
        assertInstanceOf(IllegalStateException.class, unknown.getCause());
    }

    @Test
    void theServerThatHoldsTheProfileKeepsTheChoiceWhenItSaves() {
        SimpleEventBus backendEvents = new SimpleEventBus();
        ProfileServiceImpl backend = new ProfileServiceImpl(repository, "de", executor, backendEvents);
        backend.load(player, "Leon").join();
        preferences = preferences(new ProfileServiceImpl(repository, "de", executor, events),
                (uuid, change) -> backendEvents.publish(change));
        login();

        preferences.setHidden(player, true).join();
        backend.save(backend.getCached(player).orElseThrow()).join();

        assertTrue(AnnouncementPreferences.hidden(stored()));
        backend.unload(player).join();
        assertTrue(AnnouncementPreferences.hidden(stored()));
    }

    @Test
    void theProxyWriteLeavesTheNewerDataOfTheServerToItsNextSave() {
        SimpleEventBus backendEvents = new SimpleEventBus();
        ProfileServiceImpl backend = new ProfileServiceImpl(repository, "de", executor, backendEvents);
        backend.load(player, "Leon").join().setXp(77L);
        preferences = preferences(new ProfileServiceImpl(repository, "de", executor, events),
                (uuid, change) -> backendEvents.publish(change));
        login();

        assertTrue(preferences.setHidden(player, true).join());

        assertTrue(AnnouncementPreferences.hidden(stored()));
        assertEquals(0L, stored().getXp());
        backend.unload(player).join();
        assertTrue(AnnouncementPreferences.hidden(stored()));
        assertEquals(77L, stored().getXp());
    }

    @Test
    void quickChangesAreStoredInTheOrderTheyWereMade() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        List<CompletableFuture<Boolean>> changes = new ArrayList<>();

        for (int round = 0; round < 10; round++) {
            changes.add(preferences.setHidden(player, round % 2 == 0));
        }
        changes.forEach(CompletableFuture::join);

        assertFalse(AnnouncementPreferences.hidden(stored()));
        assertTrue(changes.stream().allMatch(CompletableFuture::join));
        online.put(player, "Leon");
        preferences.joined(player);
        assertFalse(preferences.hidden(player).join());
    }

    @Test
    void quickChangesOfAPlayerWithoutProfileEndWithTheLastOne() {
        login();

        CompletableFuture<Boolean> first = preferences.setHidden(player, true);
        CompletableFuture<Boolean> second = preferences.setHidden(player, false);
        CompletableFuture<Boolean> third = preferences.setHidden(player, true);
        CompletableFuture.allOf(first, second, third).join();

        assertTrue(AnnouncementPreferences.hidden(stored()));
        assertTrue(preferences.hides(player));
    }

    @Test
    void changesFromManyThreadsEndWithTheSameWinnerInMemoryAndStorage() throws InterruptedException {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        login();
        List<Thread> threads = new ArrayList<>();
        List<CompletableFuture<Boolean>> changes = new CopyOnWriteArrayList<>();

        for (int index = 0; index < 32; index++) {
            boolean hidden = index % 3 != 0;
            threads.add(Thread.ofVirtual().start(() -> changes.add(preferences.setHidden(player, hidden))));
        }
        for (Thread thread : threads) {
            thread.join();
        }
        changes.forEach(CompletableFuture::join);

        assertEquals(preferences.hides(player), AnnouncementPreferences.hidden(stored()));
        assertEquals(AnnouncementPreferences.change(player, preferences.hides(player)), relayed.getLast());
    }

    @Test
    void aProfileThatAppearedMeanwhileIsChangedInsteadOfReplaced() {
        ProfileService profiles = mock(ProfileService.class);
        PlayerProfile profile = PlayerProfile.create(player, "Leon", "de");
        when(profiles.modify(eq(player), any())).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("no profile stored for " + player)),
                CompletableFuture.completedFuture(profile));
        when(profiles.find(player)).thenReturn(CompletableFuture.completedFuture(Optional.of(profile)));
        online.put(player, "Leon");
        preferences = preferences(profiles, (uuid, change) -> relayed.add(change));

        assertTrue(preferences.setHidden(player, true).join());

        verify(profiles, times(2)).modify(eq(player), any());
        verify(profiles, never()).save(any());
    }

    @Test
    void otherStorageErrorsNeverCreateAProfile() {
        ProfileService profiles = mock(ProfileService.class);
        when(profiles.modify(eq(player), any())).thenReturn(
                CompletableFuture.failedFuture(new UncheckedIOException(new IOException("disk full"))));
        online.put(player, "Leon");
        preferences = preferences(profiles, (uuid, change) -> relayed.add(change));

        CompletionException failed = assertThrows(CompletionException.class,
                () -> preferences.setHidden(player, true).join());

        assertInstanceOf(UncheckedIOException.class, failed.getCause());
        verify(profiles, never()).save(any());
        verify(profiles, never()).find(player);
    }

    @Test
    void aServerConnectionThatIsGoingAwayDoesNotStopTheChange() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        preferences = preferences(new ProfileServiceImpl(repository, "de", executor, events), (uuid, change) -> {
            throw new IllegalStateException("Not connected to server!");
        });
        login();

        assertTrue(preferences.setHidden(player, true).join());

        assertTrue(preferences.hides(player));
        assertTrue(AnnouncementPreferences.hidden(stored()));
        assertEquals(2, published.size());
        preferences.resync(player);
    }

    @Test
    void handlersMayWaitForTheSamePlayerWithoutHanging() {
        repository.save(PlayerProfile.create(player, "Leon", "de"));
        List<Boolean> seen = new CopyOnWriteArrayList<>();
        events.subscribe(AnnouncementVisibilityChangedEvent.class, event -> {
            if (seen.isEmpty()) {
                seen.add(preferences.setHidden(player, true).join());
                seen.add(preferences.hidden(player).join());
            }
        });

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> preferences.setHidden(player, true).join());

        assertEquals(List.of(false, true), seen);
    }

    @Test
    void aChoiceMadeWhileTheLoginReadIsRunningWins() {
        ProfileService profiles = mock(ProfileService.class);
        CompletableFuture<Optional<PlayerProfile>> reading = new CompletableFuture<>();
        PlayerProfile profile = PlayerProfile.create(player, "Leon", "de");
        when(profiles.find(player)).thenReturn(reading);
        when(profiles.modify(eq(player), any())).thenReturn(CompletableFuture.completedFuture(profile));
        preferences = preferences(profiles, (uuid, change) -> relayed.add(change));

        preferences.joined(player);
        assertTrue(preferences.setHidden(player, true).join());
        PlayerProfile old = PlayerProfile.create(player, "Leon", "de");
        reading.complete(Optional.of(old));

        assertTrue(preferences.hides(player));
        assertTrue(preferences.hidden(player).join());
    }

    @Test
    void aFailedLoginReadCountsAsShown() {
        ProfileService profiles = mock(ProfileService.class);
        when(profiles.find(player)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("down")));
        preferences = preferences(profiles, (uuid, change) -> relayed.add(change));

        preferences.joined(player);

        assertFalse(preferences.hides(player));
        assertFalse(preferences.hidden(player).join());
    }
}
