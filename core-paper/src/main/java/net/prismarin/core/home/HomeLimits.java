// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import net.prismarin.api.home.HomeService;

public final class HomeLimits {

    public static final int UNLIMITED = Integer.MAX_VALUE;

    private static final String UNLIMITED_SUFFIX = "unlimited";

    private HomeLimits() {
        throw new AssertionError();
    }

    public static int limit(Iterable<String> grantedPermissions, int defaultLimit) {
        int highest = -1;
        for (String permission : grantedPermissions) {
            if (permission == null || !permission.startsWith(HomeService.LIMIT_PREFIX)) {
                continue;
            }
            String suffix = permission.substring(HomeService.LIMIT_PREFIX.length());
            if (suffix.equalsIgnoreCase(UNLIMITED_SUFFIX)) {
                return UNLIMITED;
            }
            try {
                int value = Integer.parseInt(suffix);
                if (value >= 0) {
                    highest = Math.max(highest, value);
                }
            } catch (NumberFormatException ignored) {
                continue;
            }
        }
        return highest >= 0 ? highest : Math.max(0, defaultLimit);
    }

    public static boolean reached(int count, int limit) {
        return limit != UNLIMITED && count >= limit;
    }
}
