// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public record MaintenanceSchedule(UUID id, MaintenanceTarget target, String kind, String reason,
                                  Optional<Instant> start, Optional<Instant> end) {

    public static final Duration MAX_DELAY = Duration.ofDays(14);
    public static final int MAX_REASON = 200;

    private static final Pattern KIND = Pattern.compile("[a-z0-9_-]{0,32}");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}+");

    public MaintenanceSchedule {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(target, "target");
        kind = kind == null ? "" : kind.strip().toLowerCase(Locale.ROOT);
        reason = reason == null ? "" : CONTROL.matcher(reason).replaceAll(" ").strip();
        start = start == null ? Optional.empty() : start;
        end = end == null ? Optional.empty() : end;
        if (!KIND.matcher(kind).matches()) {
            throw new IllegalArgumentException("'" + kind + "' is no kind of maintenance");
        }
        if (reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("the reason is longer than " + MAX_REASON + " characters");
        }
        if (start.isPresent() && end.isPresent() && !end.get().isAfter(start.get())) {
            throw new IllegalArgumentException("the maintenance ends before it starts");
        }
    }

    public static MaintenanceSchedule of(MaintenanceTarget target) {
        return new MaintenanceSchedule(UUID.randomUUID(), target, "", "", Optional.empty(), Optional.empty());
    }

    public MaintenanceSchedule withKind(String kind) {
        return new MaintenanceSchedule(id, target, kind, reason, start, end);
    }

    public MaintenanceSchedule withReason(String reason) {
        return new MaintenanceSchedule(id, target, kind, reason, start, end);
    }

    public MaintenanceSchedule startingAt(Instant start) {
        return new MaintenanceSchedule(id, target, kind, reason, Optional.of(start), end);
    }

    public MaintenanceSchedule endingAt(Instant end) {
        return new MaintenanceSchedule(id, target, kind, reason, start, Optional.of(end));
    }
}
