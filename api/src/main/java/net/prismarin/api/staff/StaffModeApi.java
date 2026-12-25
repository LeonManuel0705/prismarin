// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.staff;

import java.util.Optional;

public final class StaffModeApi {

    private static volatile StaffModeService staffMode;

    private StaffModeApi() {
        throw new AssertionError();
    }

    public static Optional<StaffModeService> staffMode() {
        return Optional.ofNullable(staffMode);
    }

    public static void register(StaffModeService service) {
        staffMode = service;
    }

    public static void unregister() {
        staffMode = null;
    }
}
