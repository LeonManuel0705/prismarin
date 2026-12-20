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
