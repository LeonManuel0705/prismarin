// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public record MaintenanceWindow(String id, MaintenanceTarget target, String kind, String reason, Instant start,
                                Optional<Instant> end, String actor, boolean active, boolean blockOnly) {

    public MaintenanceWindow {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(start, "start");
        kind = kind == null ? "" : kind;
        reason = reason == null ? "" : reason;
        end = end == null ? Optional.empty() : end;
        actor = actor == null ? "" : actor;
    }

    public boolean planned() {
        return !active;
    }

    public boolean covers(String server, String group) {
        return target.includes(server, group);
    }

    public Duration startsIn(Instant now) {
        return atLeastZero(Duration.between(now, start));
    }

    public Optional<Duration> left(Instant now) {
        return end.map(until -> atLeastZero(Duration.between(now, until)));
    }

    private static Duration atLeastZero(Duration duration) {
        return duration.isNegative() ? Duration.ZERO : duration;
    }
}
