// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.player;

import java.util.Optional;
import java.util.UUID;

@FunctionalInterface
public interface RankSource {

    Optional<RankDisplay> rank(UUID player);
}
