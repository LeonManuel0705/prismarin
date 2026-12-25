// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.moderation;

import net.prismarin.api.event.PrismarinEvent;

public record ReportClaimedEvent(Report report, String staff, String previous) implements PrismarinEvent {
}
