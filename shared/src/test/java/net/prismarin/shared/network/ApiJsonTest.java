// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class ApiJsonTest {

    record Holder(Duration duration) {
    }

    @Test
    void durationsTooLongForMillisecondsAreSentAsTheLargestValue() {
        JsonElement tree = ApiJson.tree(new Holder(ChronoUnit.FOREVER.getDuration()));
        assertEquals(Long.MAX_VALUE, tree.getAsJsonObject().get("duration").getAsLong());
        assertEquals(Duration.ofMinutes(5), ApiJson.read(ApiJson.tree(new Holder(Duration.ofMinutes(5))),
                Holder.class).duration());
    }
}
