// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record MentionTarget(UUID id, List<MentionSpan> spans, boolean named, boolean hidden) {

    public MentionTarget {
        Objects.requireNonNull(id, "id");
        spans = List.copyOf(spans);
    }
}
