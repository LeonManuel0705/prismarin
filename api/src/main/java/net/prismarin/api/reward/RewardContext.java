// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.reward;

import java.util.Objects;
import java.util.UUID;

public record RewardContext(String source, UUID player, String name, int streak, String detail) {

    public static final String DAILY = "daily";
    public static final String VOTE = "vote";
    public static final String PLAYTIME = "playtime";

    public RewardContext {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(player, "player");
        name = name == null ? "" : name;
        detail = detail == null ? "" : detail;
    }
}
