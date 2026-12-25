// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.moderation;

import java.util.Objects;

public record ReportSubmission(Report report, ReportOutcome outcome) {

    public ReportSubmission {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(outcome, "outcome");
    }
}
