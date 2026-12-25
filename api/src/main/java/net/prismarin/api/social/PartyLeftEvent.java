// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.social;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record PartyLeftEvent(Party party, UUID player, Reason reason) implements PrismarinEvent {

    public enum Reason {
        LEFT,
        KICKED,
        DISCONNECTED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Reason> byId(String id) {
            for (Reason reason : values()) {
                if (reason.id().equals(id)) {
                    return Optional.of(reason);
                }
            }
            return Optional.empty();
        }
    }
}
