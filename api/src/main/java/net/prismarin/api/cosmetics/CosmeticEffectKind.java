// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.cosmetics;

@FunctionalInterface
public interface CosmeticEffectKind {

    void frame(CosmeticEffectFrame frame);

    default void end(CosmeticEffectFrame frame) {
    }
}
