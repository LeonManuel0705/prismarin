// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface WarpService {

    String PERMISSION_USE = "prismarin.warps.use";
    String PERMISSION_MANAGE = "prismarin.warps.manage";
    String PERMISSION_BYPASS_RULES = "prismarin.warps.bypass-rules";

    CompletableFuture<List<Warp>> warps();

    CompletableFuture<Optional<Warp>> warp(String name);

    CompletableFuture<WarpSetResult> set(Warp warp);

    CompletableFuture<Boolean> delete(String name);

    CompletableFuture<Boolean> teleport(UUID player, String name);
}
