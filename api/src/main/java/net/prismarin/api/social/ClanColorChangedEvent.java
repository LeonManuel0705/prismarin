// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.social;

import net.prismarin.api.event.PrismarinEvent;

public record ClanColorChangedEvent(Clan clan, String previous) implements PrismarinEvent {
}
