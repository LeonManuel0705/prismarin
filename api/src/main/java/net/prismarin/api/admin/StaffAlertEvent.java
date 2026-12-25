// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.util.Objects;
import net.prismarin.api.event.PrismarinEvent;

public record StaffAlertEvent(StaffAlert alert, String server) implements PrismarinEvent {

    public StaffAlertEvent {
        Objects.requireNonNull(alert, "alert");
        server = server == null ? "" : server;
    }
}
