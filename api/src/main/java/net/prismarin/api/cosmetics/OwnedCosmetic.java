// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.cosmetics;

import java.util.Objects;

public record OwnedCosmetic(String id, CosmeticSource source, long at) {

    public OwnedCosmetic {
        Objects.requireNonNull(id, "id");
        source = source == null ? CosmeticSource.PLUGIN : source;
    }
}
