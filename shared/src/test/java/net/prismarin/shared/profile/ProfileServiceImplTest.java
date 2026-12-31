// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.prismarin.api.economy.BalanceChangedEvent;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.level.LevelChangedEvent;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import net.prismarin.shared.economy.EconomyServiceImpl;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.storage.JsonFileProfileRepository;
import net.prismarin.shared.storage.ProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProfileServiceImplTest {

    @TempDir
    Path dataDirectory;

    private JsonFileProfileRepository repository;
    private ExecutorService executor;
    private final SimpleEventBus events = new SimpleEventBus();
    private ProfileServiceImpl service;
    private final UUID uuid = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        repository = new JsonFileProfileRepository(dataDirectory);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        service = new ProfileServiceImpl(repository, "de", executor, events);
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Test
    void loadCreatesCachesAndPersistsFreshProfile() {
        PlayerProfile profile = service.load(uuid, "Leon").join();

        assertEquals("Leon", profile.getName());
        assertEquals("de", profile.getLocale());
        assertTrue(service.getCached(uuid).isPresent());
        assertTrue(repository.find(uuid).isPresent());
    }

    @Test
    void unloadPersistsFinalStateAndEvicts() {
        PlayerProfile profile = service.load(uuid, "Leon").join();
        profile.setLocale("en");

        service.unload(uuid).join();

        assertTrue(service.getCached(uuid).isEmpty());
        assertEquals("en", repository.find(uuid).orElseThrow().getLocale());
    }

    @Test
    void quickRelogNeverLosesTheCachedProfile() {
        service.load(uuid, "Leon").join();

        CompletableFuture<Void> unload = service.unload(uuid);
        CompletableFuture<PlayerProfile> reload = service.load(uuid, "Leon");
        CompletableFuture.allOf(unload, reload).join();

        assertTrue(service.getCached(uuid).isPresent());
    }

    @Test
    void concurrentModifiesOfUncachedProfileLoseNoUpdates() {
        repository.save(PlayerProfile.create(uuid, "Leon", "de"));
        int updates = 25;

        CompletableFuture<?>[] pending = new CompletableFuture<?>[updates];
        for (int i = 0; i < updates; i++) {
            pending[i] = service.modify(uuid, profile -> profile.setXp(profile.getXp() + 1L));
        }
        CompletableFuture.allOf(pending).join();

        assertEquals(updates, repository.find(uuid).orElseThrow().getXp());
    }

    @Test
    void savePreservesAtomicBalanceChanges() {
        PlayerProfile profile = service.load(uuid, "Leon").join();
        repository.incrementCurrency(uuid, Currency.COINS, 100L, true);

        service.save(profile).join();

        assertEquals(100L, repository.find(uuid).orElseThrow().balance(Currency.COINS));
    }

    @Test
    void settingEventsUpdateTheCachedProfileSoItsNextSaveKeepsThem() {
        PlayerProfile profile = service.load(uuid, "Leon").join();

        events.publish(new ProfileSettingChangedEvent(uuid, "announcements.hidden", "true"));
        service.save(profile).join();

        assertEquals("true", repository.find(uuid).orElseThrow().getSettings().get("announcements.hidden"));
        events.publish(new ProfileSettingChangedEvent(uuid, "announcements.hidden", ""));
        assertFalse(service.getCached(uuid).orElseThrow().getSettings().containsKey("announcements.hidden"));
        events.publish(new ProfileSettingChangedEvent(UUID.randomUUID(), "vanished", "true"));
        assertFalse(service.getCached(uuid).orElseThrow().getSettings().containsKey("vanished"));
    }

    @Test
    void balanceEventsUpdateTheCachedProfile() {
        service.load(uuid, "Leon").join();
        events.publish(new BalanceChangedEvent(uuid, Currency.COINS, BalanceChangedEvent.Type.DEPOSIT, 5L, 55L));
        assertEquals(55L, service.getCached(uuid).orElseThrow().balance(Currency.COINS));
    }

    @Test
    void aBookingWhoseAnswerWasLostShowsUpAsSoonAsTheStorageAnswersAgain() throws InterruptedException {
        AtomicInteger down = new AtomicInteger();
        ProfileRepository losing = mock(ProfileRepository.class, call -> {
            Object answer = call.getMethod().invoke(repository, call.getArguments());
            if (call.getMethod().getName().equals("incrementCurrency")) {
                down.set(2);
                throw new IllegalStateException("connection reset");
            }
            if (down.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                throw new IllegalStateException("connection refused");
            }
            return answer;
        });
        service = new ProfileServiceImpl(losing, "de", executor, events, null,
                Collections.nCopies(3, Duration.ofMillis(5)));
        EconomyServiceImpl economy = new EconomyServiceImpl(losing, executor, List.of(Currency.COINS), Currency.COINS,
                events);
        PlayerProfile profile = service.load(uuid, "Leon").join();
        profile.setProgress(4, 2L, "");

        assertThrows(CompletionException.class, () -> economy.deposit(uuid, Currency.COINS, 40L).join());
        assertEquals(0L, profile.balance(Currency.COINS));

        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (profile.balance(Currency.COINS) == 0L && System.nanoTime() < limit) {
            Thread.sleep(5);
        }
        assertEquals(40L, profile.balance(Currency.COINS));
        assertEquals(4, profile.getLevel());
    }

    private ProfileServiceImpl otherServer(SimpleEventBus bus) {
        return new ProfileServiceImpl(repository, "de", executor, bus);
    }

    @Test
    void aPeriodicSaveKeepsALevelThatAnotherServerSet() {
        ProfileServiceImpl other = otherServer(new SimpleEventBus());
        PlayerProfile here = service.load(uuid, "Leon").join();

        other.modify(uuid, profile -> profile.setProgress(50, 7L, "command")).join();
        service.save(here).join();

        PlayerProfile stored = repository.find(uuid).orElseThrow();
        assertEquals(50, stored.getLevel());
        assertEquals(7L, stored.getXp());
        assertEquals(50, here.getLevel());
        assertEquals(7L, here.getXp());
    }

    @Test
    void theQuitSaveKeepsWhatTheNextServerChanged() {
        ProfileServiceImpl next = otherServer(new SimpleEventBus());
        repository.save(PlayerProfile.create(uuid, "Leon", "de"));
        service.load(uuid, "Leon").join().getSettings().put("here", "1");
        next.load(uuid, "Leon").join();

        next.modify(uuid, profile -> {
            profile.addXp(30L);
            profile.getSettings().put("vanish", "true");
        }).join();
        service.unload(uuid).join();

        PlayerProfile stored = repository.find(uuid).orElseThrow();
        assertEquals(30L, stored.getXp());
        assertEquals("true", stored.getSettings().get("vanish"));
        assertEquals("1", stored.getSettings().get("here"));
    }

    @Test
    void ownChangesWinAndARemovedSettingStaysRemoved() {
        ProfileServiceImpl other = otherServer(new SimpleEventBus());
        PlayerProfile first = PlayerProfile.create(uuid, "Leon", "de");
        first.getSettings().put("mentions", "off");
        first.getSettings().put("breaks", "off");
        first.getSettings().put("kick", "5");
        repository.save(first);
        PlayerProfile here = service.load(uuid, "Leon").join();

        here.getSettings().remove("mentions");
        here.getSettings().put("kick", "9");
        here.setLocale("en");
        other.modify(uuid, profile -> {
            profile.getSettings().remove("breaks");
            profile.getSettings().put("kick", "7");
        }).join();
        service.save(here).join();

        PlayerProfile stored = repository.find(uuid).orElseThrow();
        assertEquals(Map.of("kick", "9"), Map.copyOf(stored.getSettings()));
        assertEquals("en", stored.getLocale());
        assertEquals(Map.of("kick", "9"), Map.copyOf(here.getSettings()));
    }

    @Test
    void aSettingFromTheProxyDoesNotHideALaterChangeElsewhere() {
        ProfileServiceImpl other = otherServer(new SimpleEventBus());
        PlayerProfile here = service.load(uuid, "Leon").join();

        other.modify(uuid, profile -> profile.getSettings().put("mentions.sound", "bell")).join();
        events.publish(new ProfileSettingChangedEvent(uuid, "mentions.sound", "bell"));
        other.modify(uuid, profile -> profile.getSettings().put("mentions.sound", "chime")).join();
        service.save(here).join();

        assertEquals("chime", repository.find(uuid).orElseThrow().getSettings().get("mentions.sound"));
        assertEquals("chime", here.getSettings().get("mentions.sound"));
    }

    @Test
    void levelsTakenOverFromTheStorageFireNoSecondEvent() {
        ProfileServiceImpl other = otherServer(new SimpleEventBus());
        PlayerProfile here = service.load(uuid, "Leon").join();
        AtomicInteger seen = new AtomicInteger();
        events.subscribe(LevelChangedEvent.class, event -> seen.incrementAndGet());

        other.modify(uuid, profile -> profile.setLevel(3)).join();
        service.save(here).join();
        assertEquals(3, here.getLevel());
        assertEquals(0, seen.get());

        service.modify(uuid, profile -> profile.setLevel(4)).join();
        assertEquals(1, seen.get());
    }

    @Test
    void coinsBookedOnAnotherServerShowUpWithTheNextSave() {
        PlayerProfile here = service.load(uuid, "Leon").join();

        repository.incrementCurrency(uuid, Currency.COINS, 40L, true);
        service.save(here).join();

        assertEquals(40L, here.balance(Currency.COINS));
        assertEquals(40L, repository.find(uuid).orElseThrow().balance(Currency.COINS));
    }

    @Test
    void aSecondLoginKeepsWhatIsNotSavedYet() {
        PlayerProfile here = service.load(uuid, "Leon").join();
        here.addXp(25L);

        assertSame(here, service.load(uuid, "Leon").join());
        assertEquals(25L, service.getCached(uuid).orElseThrow().getXp());
        service.unload(uuid).join();

        assertEquals(25L, repository.find(uuid).orElseThrow().getXp());
    }

    @Test
    void aSettingThatOnlyTheProxyAnnouncedIsSavedAndCanBeTakenBack() {
        PlayerProfile here = service.load(uuid, "Leon").join();
        here.getSettings().put("kick", "5");
        service.save(here).join();

        events.publish(new ProfileSettingChangedEvent(uuid, "kick", ""));
        events.publish(new ProfileSettingChangedEvent(uuid, "announcements.hidden", "true"));
        service.unload(uuid).join();

        assertEquals(Map.of("announcements.hidden", "true"),
                Map.copyOf(repository.find(uuid).orElseThrow().getSettings()));
    }
}
