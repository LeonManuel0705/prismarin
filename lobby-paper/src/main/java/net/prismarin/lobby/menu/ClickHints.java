// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.menu;

import java.util.Optional;

final class ClickHints {

    private ClickHints() {
        throw new AssertionError();
    }

    static Optional<String> server(boolean here, boolean selector, boolean maintenance) {
        if (selector) {
            return Optional.of("lobby.navigator.lobby-click");
        }
        if (here) {
            return Optional.of("lobby.navigator.here");
        }
        return maintenance ? Optional.empty() : Optional.of("lobby.navigator.connect");
    }

    static Optional<String> group(boolean selector, boolean maintenance, boolean joinable, boolean queue) {
        if (selector) {
            return Optional.of("lobby.navigator.lobby-click");
        }
        if (maintenance) {
            return Optional.empty();
        }
        return Optional.of(joinable ? "lobby.navigator.group-click"
                : queue ? "lobby.navigator.group-queue-click" : "lobby.navigator.group-none");
    }

    static Optional<String> lobby(boolean current, boolean permitted, boolean maintenance, boolean reachable) {
        if (current) {
            return Optional.of("lobby.selector.here");
        }
        if (!permitted) {
            return Optional.of("lobby.selector.locked");
        }
        if (maintenance) {
            return Optional.empty();
        }
        return Optional.of(reachable ? "lobby.selector.click" : "lobby.selector.unavailable");
    }
}
