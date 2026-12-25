// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.social;

import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record PartyRoleChangedEvent(Party party, UUID player, PartyRole previous, PartyRole current)
        implements PrismarinEvent {
}
