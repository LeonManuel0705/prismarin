// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.cosmetics;

import java.util.UUID;

@FunctionalInterface
public interface CosmeticViewFilter {

    boolean shows(UUID viewer, UUID wearer, CosmeticSlot slot);
}
