// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.util.List;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.shared.moderation.Durations;

public final class Escalation {

    public record Outcome(PunishmentTemplate template, int previous, int stepIndex, PunishmentTemplate.Step step) {

        public int offence() {
            return previous + 1;
        }

        public int level() {
            return stepIndex + 1;
        }

        public int levels() {
            return template.steps().size();
        }
    }

    private Escalation() {
        throw new AssertionError();
    }

    public static int previousOffences(PunishmentTemplate template, List<Punishment> history, long now,
                                       boolean countLifted) {
        long forget = template.forgetAfter() == null ? Long.MAX_VALUE : Durations.millis(template.forgetAfter());
        long since = forget >= now ? Long.MIN_VALUE : now - forget;
        return (int) history.stream()
                .filter(entry -> entry.template().equalsIgnoreCase(template.id()))
                .filter(entry -> countLifted || !entry.lifted())
                .filter(entry -> entry.createdAt() >= since)
                .count();
    }

    public static Outcome next(PunishmentTemplate template, List<Punishment> history, long now, boolean countLifted) {
        int previous = previousOffences(template, history, now, countLifted);
        return new Outcome(template, previous, template.stepIndex(previous), template.step(previous));
    }
}
