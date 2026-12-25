// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.profile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.profile.ProfileServiceImpl;
import net.prismarin.shared.storage.JsonFileProfileRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FirstJoinsTest {

    @TempDir
    Path directory;

    private final UUID leon = UUID.randomUUID();
    private final List<ExecutorService> executors = new ArrayList<>();
    private JsonFileProfileRepository storage;

    @BeforeEach
    void setUp() {
        storage = new JsonFileProfileRepository(directory);
    }

    @AfterEach
    void tearDown() {
        executors.forEach(ExecutorService::shutdownNow);
    }

    @Test
    void aNewPlayerIsGreetedOnceOnTheWholeNetwork() {
        Server lobby = server();
        Server game = server();

        lobby.login();
        assertTrue(lobby.join(false));
        assertFalse(lobby.join(false));
        lobby.quit();

        game.login();
        assertFalse(game.join(false));
        game.quit();

        lobby.login();
        assertFalse(lobby.join(false));
    }

    @Test
    void aRefusedFirstLoginStillGreetsThePlayerOnTheNextServer() {
        Server full = server();
        Server fallback = server();

        full.login();
        full.quit();

        fallback.login();
        assertTrue(fallback.join(false));
        fallback.quit();

        full.login();
        assertFalse(full.join(false));
    }

    @Test
    void playersWhoseProfileWasStoredBeforeAreNeverGreeted() {
        storage.save(PlayerProfile.create(leon, "Leon", "de"));
        Server lobby = server();

        lobby.login();
        assertFalse(lobby.join(false));
    }

    @Test
    void aPlayerWhoWasHereBeforeHisProfileExistedIsNeitherGreetedHereNorLater() {
        Server lobby = server();
        Server game = server();

        lobby.login();
        assertFalse(lobby.join(true));
        lobby.quit();

        game.login();
        assertFalse(game.join(false));
    }

    @Test
    void withoutALoadedProfileNobodyIsGreeted() {
        assertFalse(server().join(false));
    }

    private Server server() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executors.add(executor);
        SimpleEventBus events = new SimpleEventBus();
        ProfileServiceImpl profiles = new ProfileServiceImpl(storage, "en", executor, events);
        return new Server(profiles, new FirstJoins(profiles, events), leon);
    }

    private record Server(ProfileServiceImpl profiles, FirstJoins firstJoins, UUID player) {

        void login() {
            profiles.load(player, "Leon").join();
        }

        boolean join(boolean playedBefore) {
            return firstJoins.consume(player, playedBefore);
        }

        void quit() {
            profiles.unload(player).join();
        }
    }
}
