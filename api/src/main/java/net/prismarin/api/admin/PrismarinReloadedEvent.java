// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import net.prismarin.api.event.PrismarinEvent;

public record PrismarinReloadedEvent(ReloadResult result, String actor) implements PrismarinEvent {
}
