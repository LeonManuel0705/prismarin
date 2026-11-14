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
