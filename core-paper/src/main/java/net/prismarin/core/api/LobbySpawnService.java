// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import java.util.Optional;
import net.prismarin.api.event.Subscription;

public interface LobbySpawnService {

    Subscription register(LobbySpawnProvider provider);

    Optional<LobbySpawnProvider> provider();
}
