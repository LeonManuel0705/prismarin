// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public interface ServerStatusService {

    List<ServerStatus> statuses();

    Optional<ServerStatus> status(String name);

    CompletableFuture<List<ServerStatus>> refresh();
}
