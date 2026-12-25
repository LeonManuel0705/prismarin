// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

public enum WarpSetResult {
    CREATED,
    REPLACED,
    CANCELLED;

    public boolean success() {
        return this != CANCELLED;
    }
}
