// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import com.google.gson.JsonParser;

public final class StopWire {

    public static final String CHANNEL = "prismarin:maintenance-stop";

    private StopWire() {
        throw new AssertionError();
    }

    public static String encode(StopJob job) {
        return job.json().toString();
    }

    public static StopJob decode(String payload) {
        return StopJob.read(JsonParser.parseString(payload).getAsJsonObject());
    }
}
