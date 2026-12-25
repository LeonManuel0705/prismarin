// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

public record MentionRules(boolean requireAt, int minLength, int maxTargets, boolean everyoneEnabled,
                           String everyoneWord) {

    public MentionRules {
        minLength = Math.max(1, minLength);
        maxTargets = Math.max(1, maxTargets);
        everyoneWord = everyoneWord == null ? "" : everyoneWord.strip();
    }
}
