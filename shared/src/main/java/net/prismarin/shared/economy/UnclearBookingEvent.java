// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.economy;

import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

// The connection can break after the storage booked and before it said so. Only the stored balance tells.
public record UnclearBookingEvent(UUID player) implements PrismarinEvent {
}
