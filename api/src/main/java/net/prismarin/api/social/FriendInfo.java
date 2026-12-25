// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.social;

import java.util.Objects;
import java.util.UUID;

public record FriendInfo(UUID uuid, String name, long since) {

    public FriendInfo {
        Objects.requireNonNull(uuid, "uuid");
        name = name == null ? "" : name;
    }
}
