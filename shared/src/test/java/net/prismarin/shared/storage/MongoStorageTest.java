// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MongoStorageTest {

    @Test
    void aDatabaseThatStopsAnsweringIsGivenUp() {
        assertEquals(60, seconds("mongodb://localhost:27017"));
    }

    @Test
    void theTimeLimitInTheAddressWins() {
        assertEquals(5, seconds("mongodb://localhost:27017/?socketTimeoutMS=5000"));
        assertEquals(0, seconds("mongodb://localhost:27017/?socketTimeoutMS=0"));
    }

    private static int seconds(String uri) {
        return MongoStorage.settings(uri).getSocketSettings().getReadTimeout(TimeUnit.SECONDS);
    }
}
