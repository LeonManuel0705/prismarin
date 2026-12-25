// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.world;

import java.util.Optional;
import java.util.function.Supplier;

public final class SpawnFallback {

    private SpawnFallback() {
        throw new AssertionError();
    }

    public static <L> Optional<L> choose(Optional<L> own, Supplier<Optional<L>> fallback) {
        return own.isPresent() ? own : fallback.get();
    }
}
