// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.reward;

@FunctionalInterface
public interface RewardHandler {

    void give(RewardContext context, String value);
}
