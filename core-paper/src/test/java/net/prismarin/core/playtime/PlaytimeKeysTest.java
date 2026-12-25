// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.playtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import net.prismarin.api.playtime.PlaytimeService;
import net.prismarin.api.stats.StatKeys;
import org.junit.jupiter.api.Test;

class PlaytimeKeysTest {

    @Test
    void aGroupBecomesAStatOfThePlaytimeGame() {
        assertEquals(Optional.of("playtime.bedwars"), PlaytimeKeys.group("bedwars"));
        assertEquals(Optional.of("playtime.bed-wars-2"), PlaytimeKeys.group(" Bed_Wars 2 "));
        assertEquals(Optional.of("playtime.lobby"), PlaytimeKeys.group("-LOBBY-"));
        assertEquals(PlaytimeService.GAME, StatKeys.game(PlaytimeKeys.group("lobby").orElseThrow()));
    }

    @Test
    void groupsWithoutAUsableNameGiveNoKey() {
        assertEquals(Optional.empty(), PlaytimeKeys.group(null));
        assertEquals(Optional.empty(), PlaytimeKeys.group("___"));
        assertEquals(Optional.empty(), PlaytimeKeys.group("  "));
        assertEquals(Optional.empty(), PlaytimeKeys.group("Total"));
        assertEquals(Optional.empty(), PlaytimeKeys.group("AFK"));
    }

    @Test
    void longGroupNamesAreCutToAValidKey() {
        String key = PlaytimeKeys.group("a".repeat(80)).orElseThrow();

        assertTrue(StatKeys.valid(key), key);
        assertEquals(64, key.length());
    }

    @Test
    void theGroupIsReadBackFromItsKey() {
        assertEquals(Optional.of("lobby"), PlaytimeKeys.groupOf("playtime.lobby"));
        assertEquals(Optional.of("bed-wars"), PlaytimeKeys.groupOf("Playtime.Bed-Wars"));
        assertEquals(Optional.empty(), PlaytimeKeys.groupOf(PlaytimeService.TOTAL));
        assertEquals(Optional.empty(), PlaytimeKeys.groupOf(PlaytimeService.AFK));
        assertEquals(Optional.empty(), PlaytimeKeys.groupOf("bedwars.wins"));
        assertEquals(Optional.empty(), PlaytimeKeys.groupOf("playtime"));
        assertEquals(Optional.empty(), PlaytimeKeys.groupOf("not a key"));
    }
}
