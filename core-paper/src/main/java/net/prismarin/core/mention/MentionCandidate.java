package net.prismarin.core.mention;

import java.util.Objects;
import java.util.UUID;

public record MentionCandidate(UUID id, String name, boolean hidden, boolean enabled) {

    public MentionCandidate {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
    }
}
