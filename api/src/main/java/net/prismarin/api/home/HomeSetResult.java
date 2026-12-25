// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.home;

public enum HomeSetResult {
    CREATED,
    REPLACED,
    LIMIT_REACHED,
    CANCELLED;

    public boolean success() {
        return this == CREATED || this == REPLACED;
    }
}
