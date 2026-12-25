// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import java.util.Locale;
import java.util.function.Predicate;
import net.prismarin.api.admin.MaintenanceTarget;

public final class MaintenanceNodes {

    public static final String BYPASS = "prismarin.maintenance.bypass";
    public static final String JOIN = "prismarin.maintenance.join.";

    private MaintenanceNodes() {
        throw new AssertionError();
    }

    public static boolean open(Predicate<String> granted, MaintenanceTarget target, String kind, String server,
                               String group) {
        if (granted.test(BYPASS)) {
            return true;
        }
        if (kind.isEmpty()) {
            return false;
        }
        String join = JOIN + kind;
        if (granted.test(join)) {
            return true;
        }
        if (target.isNetwork()) {
            return false;
        }
        return server != null && granted.test(join + ".server." + server.toLowerCase(Locale.ROOT))
                || group != null && granted.test(join + ".group." + group.toLowerCase(Locale.ROOT));
    }
}
