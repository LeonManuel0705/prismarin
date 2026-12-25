// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.social;

import java.util.Objects;
import java.util.UUID;

public record PartyMember(UUID uuid, String name, PartyRole role) {

    public PartyMember {
        Objects.requireNonNull(uuid, "uuid");
        Objects.requireNonNull(role, "role");
        name = name == null ? "" : name;
    }
}
