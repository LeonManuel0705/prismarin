// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.server;

public enum GameState {
    UNKNOWN,
    WAITING,
    STARTING,
    RUNNING,
    ENDING,
    RESTARTING;

    public boolean joinable() {
        return this == UNKNOWN || this == WAITING || this == STARTING;
    }
}
