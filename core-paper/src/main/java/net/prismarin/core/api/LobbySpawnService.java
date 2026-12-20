package net.prismarin.core.api;

import java.util.Optional;
import net.prismarin.api.event.Subscription;

public interface LobbySpawnService {

    Subscription register(LobbySpawnProvider provider);

    Optional<LobbySpawnProvider> provider();
}
