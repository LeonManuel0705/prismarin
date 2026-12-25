// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.announcement;

import java.util.Locale;
import java.util.Objects;

public record AnnouncementResult(Status status, int receivers) {

    public enum Status {
        SENT,
        NO_RECEIVERS,
        CANCELLED,
        UNKNOWN;

        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    public AnnouncementResult {
        Objects.requireNonNull(status, "status");
        receivers = status == Status.SENT ? Math.max(0, receivers) : 0;
    }

    public static AnnouncementResult sent(int receivers) {
        return new AnnouncementResult(Status.SENT, receivers);
    }

    public static AnnouncementResult of(Status status) {
        return new AnnouncementResult(status, 0);
    }

    public boolean sent() {
        return status == Status.SENT;
    }
}
