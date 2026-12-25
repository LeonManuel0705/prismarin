// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.server;

public interface GameStateService {

    GameState state();

    String stateText();

    void state(GameState state);

    void state(GameState state, String text);

    void reset();
}
