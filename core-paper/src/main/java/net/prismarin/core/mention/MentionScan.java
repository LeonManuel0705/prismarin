// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.util.List;

public record MentionScan(List<MentionTarget> targets, List<MentionSpan> everyone) {

    public static final MentionScan NONE = new MentionScan(List.of(), List.of());

    public MentionScan {
        targets = List.copyOf(targets);
        everyone = List.copyOf(everyone);
    }

    public boolean empty() {
        return targets.isEmpty();
    }
}
