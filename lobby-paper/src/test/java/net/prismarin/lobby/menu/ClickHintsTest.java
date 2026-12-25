// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ClickHintsTest {

    private static Optional<String> navigator(String key) {
        return Optional.of("lobby.navigator." + key);
    }

    private static Optional<String> selector(String key) {
        return Optional.of("lobby.selector." + key);
    }

    @Test
    void aServerInMaintenancePromisesNoConnection() {
        assertEquals(navigator("connect"), ClickHints.server(false, false, false));
        assertEquals(Optional.empty(), ClickHints.server(false, false, true));
        assertEquals(navigator("here"), ClickHints.server(true, false, true));
        assertEquals(navigator("lobby-click"), ClickHints.server(true, true, true));
    }

    @Test
    void aGroupInMaintenanceOffersNeitherPlayNorQueue() {
        assertEquals(navigator("group-click"), ClickHints.group(false, false, true, true));
        assertEquals(navigator("group-queue-click"), ClickHints.group(false, false, false, true));
        assertEquals(navigator("group-none"), ClickHints.group(false, false, false, false));
        assertEquals(Optional.empty(), ClickHints.group(false, true, true, true));
        assertEquals(Optional.empty(), ClickHints.group(false, true, false, false));
        assertEquals(navigator("lobby-click"), ClickHints.group(true, true, false, false));
    }

    @Test
    void aLobbyInMaintenanceIsNotCalledUnavailable() {
        assertEquals(selector("click"), ClickHints.lobby(false, true, false, true));
        assertEquals(selector("unavailable"), ClickHints.lobby(false, true, false, false));
        assertEquals(Optional.empty(), ClickHints.lobby(false, true, true, true));
        assertEquals(selector("locked"), ClickHints.lobby(false, false, true, true));
        assertEquals(selector("here"), ClickHints.lobby(true, true, true, true));
    }
}
