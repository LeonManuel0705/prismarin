// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api;

import java.util.List;

public final class PrismarinSystems {

    public static final String ECONOMY = "economy";
    public static final String LEVELS = "levels";
    public static final String NETWORK_STATUS = "network-status";

    public static final List<String> ALL = List.of(ECONOMY, LEVELS, NETWORK_STATUS);

    private PrismarinSystems() {
        throw new AssertionError();
    }
}
