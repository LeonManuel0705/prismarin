// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.spawn;

import com.google.inject.Singleton;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.prismarin.api.event.Subscription;
import net.prismarin.core.api.LobbySpawnProvider;
import net.prismarin.core.api.LobbySpawnService;

@Singleton
public final class LobbySpawnRegistry implements LobbySpawnService {

    private final AtomicReference<LobbySpawnProvider> current = new AtomicReference<>();

    @Override
    public Subscription register(LobbySpawnProvider provider) {
        Objects.requireNonNull(provider, "provider");
        current.set(provider);
        return () -> current.compareAndSet(provider, null);
    }

    @Override
    public Optional<LobbySpawnProvider> provider() {
        return Optional.ofNullable(current.get());
    }
}
