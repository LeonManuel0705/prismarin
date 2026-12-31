// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageMigrationTest {

    @TempDir
    Path directory;

    private CoreConfig config(CoreConfig.StorageMode mode) {
        return new CoreConfig("test", mode, "", "", false, "", 0, "", "de", Branding.DEFAULT,
                List.of(Currency.COINS, Currency.GEMS), Currency.COINS, Map.of(), Map.of(), true, SqlSettings.DEFAULT);
    }

    @Test
    void movesProfilesBalancesAndDocumentsFromJsonToSqlite() {
        UUID player = UUID.randomUUID();
        try (ProfileStorage json = ProfileStorage.create(config(CoreConfig.StorageMode.LOCAL), directory);
             ProfileStorage sqlite = ProfileStorage.create(config(CoreConfig.StorageMode.SQLITE), directory)) {
            json.repository().save(PlayerProfile.create(player, "Leon", "de"));
            json.repository().incrementCurrency(player, Currency.COINS, 120L, true);
            json.repository().incrementCurrency(player, Currency.GEMS, 4L, true);
            json.documents().save("punishments", "abc", "{\"id\":\"abc\"}");
            json.documents().save("names", "leon", "{\"uuid\":\"" + player + "\"}");

            StorageMigration.Result result = StorageMigration.run(json, sqlite);

            assertEquals(1, result.profiles());
            assertEquals(2, result.balances());
            assertEquals(2, result.documents());
            PlayerProfile moved = sqlite.repository().find(player).orElseThrow();
            assertEquals("Leon", moved.getName());
            assertEquals(120L, moved.balance(Currency.COINS));
            assertEquals(4L, moved.balance(Currency.GEMS));
            assertEquals(Optional.of("{\"id\":\"abc\"}"), sqlite.documents().find("punishments", "abc"));
        }
    }

    @Test
    void movesEveryCollectionOfTheSourceIncludingOnesAddedLater() {
        try (ProfileStorage json = ProfileStorage.create(config(CoreConfig.StorageMode.LOCAL), directory);
             ProfileStorage sqlite = ProfileStorage.create(config(CoreConfig.StorageMode.SQLITE), directory)) {
            json.documents().save("clans", "c1", "{\"name\":\"Hero\"}");
            json.documents().save("cosmetics", "p1", "{\"owned\":[\"halo\"]}");
            json.documents().save("friends", "p1", "{\"friends\":[]}");
            json.documents().save("nick-claims", "n1", "{\"owner\":\"p1\"}");
            json.documents().save("alt-accounts", "a1", "{\"accounts\":[]}");
            json.documents().save("presence", "p1", "{\"online\":false}");
            json.documents().save(PluginCollections.physical("bedwars", "maps"), "m1", "{\"name\":\"Castle\"}");

            StorageMigration.Result result = StorageMigration.run(json, sqlite);

            assertEquals(7, result.documents());
            assertEquals(json.documents().collections(), sqlite.documents().collections());
            assertEquals(Optional.of("{\"owned\":[\"halo\"]}"), sqlite.documents().find("cosmetics", "p1"));
            assertEquals(Optional.of("{\"name\":\"Castle\"}"),
                    sqlite.documents().find(PluginCollections.physical("bedwars", "maps"), "m1"));
        }
    }

    @Test
    void copiesAndBrokenFilesAreNotTakenForDataAndABrokenOneMovesFromItsCopy() throws IOException {
        UUID player = UUID.randomUUID();
        try (ProfileStorage json = ProfileStorage.create(config(CoreConfig.StorageMode.LOCAL), directory);
             ProfileStorage sqlite = ProfileStorage.create(config(CoreConfig.StorageMode.SQLITE), directory)) {
            json.repository().save(PlayerProfile.create(player, "Leon", "de"));
            json.repository().incrementCurrency(player, Currency.COINS, 120L, true);
            json.documents().save("clans", "c1", "{\"name\":\"Hero\"}");
            json.close();
            Files.write(directory.resolve("profiles").resolve(player + ".json"), new byte[300]);
            Files.write(directory.resolve("documents").resolve("clans").resolve("6331.json"), new byte[0]);

            StorageMigration.Result result = StorageMigration.run(json, sqlite);

            assertEquals(1, result.profiles());
            assertEquals(1, result.documents());
            assertEquals(120L, sqlite.repository().find(player).orElseThrow().balance(Currency.COINS));
            assertEquals(Optional.of("{\"name\":\"Hero\"}"), sqlite.documents().find("clans", "c1"));
        }
    }

    @Test
    void documentsWithLongIdsMoveToo() {
        String collection = PluginCollections.physical("bedwars", "maps");
        String id = "map-" + "x".repeat(124);
        try (ProfileStorage json = ProfileStorage.create(config(CoreConfig.StorageMode.LOCAL), directory);
             ProfileStorage sqlite = ProfileStorage.create(config(CoreConfig.StorageMode.SQLITE), directory)) {
            json.documents().save(collection, id, "{\"name\":\"Castle\"}");

            StorageMigration.Result result = StorageMigration.run(json, sqlite);

            assertEquals(1, result.documents());
            assertEquals(Optional.of("{\"name\":\"Castle\"}"), sqlite.documents().find(collection, id));
        }
    }
}
