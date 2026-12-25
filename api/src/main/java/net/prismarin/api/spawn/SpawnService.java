// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.spawn;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.api.teleport.NetworkLocation;

public interface SpawnService {

    String PERMISSION_USE = "prismarin.spawn.use";
    String PERMISSION_SET = "prismarin.spawn.set";
    String PERMISSION_BYPASS_RULES = "prismarin.spawn.bypass-rules";

    CompletableFuture<Optional<NetworkLocation>> spawn(String server, String world);

    CompletableFuture<Void> set(NetworkLocation spawn);

    CompletableFuture<Boolean> clear(String server, String world);

    CompletableFuture<Boolean> teleport(UUID player);
}
