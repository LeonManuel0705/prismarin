// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public interface UpdateService {

    String currentVersion();

    Optional<UpdateInfo> available();

    CompletableFuture<Optional<UpdateInfo>> check();
}
