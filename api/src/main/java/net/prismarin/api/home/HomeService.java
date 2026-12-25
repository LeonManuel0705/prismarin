// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface HomeService {

    String PERMISSION_USE = "prismarin.homes.use";
    String PERMISSION_OTHERS = "prismarin.homes.others";
    String PERMISSION_BYPASS_RULES = "prismarin.homes.bypass-rules";
    String LIMIT_PREFIX = "prismarin.homes.limit.";
    String PERMISSION_UNLIMITED = LIMIT_PREFIX + "unlimited";

    CompletableFuture<List<Home>> homes(UUID player);

    CompletableFuture<Optional<Home>> home(UUID player, String name);

    CompletableFuture<HomeSetResult> set(UUID player, Home home);

    CompletableFuture<Boolean> delete(UUID player, String name);

    CompletableFuture<OptionalInt> limit(UUID player);

    CompletableFuture<Boolean> teleport(UUID player, String name);
}
