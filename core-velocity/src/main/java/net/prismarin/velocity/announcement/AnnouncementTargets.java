// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.prismarin.api.announcement.Announcement;

public final class AnnouncementTargets {

    public record Candidate(UUID player, String server, String group, Predicate<String> permissions, boolean hidden) {

        public Candidate {
            Objects.requireNonNull(player, "player");
            server = server == null ? "" : server;
            group = group == null ? "" : group;
            permissions = permissions == null ? permission -> false : permissions;
        }
    }

    private AnnouncementTargets() {
        throw new AssertionError();
    }

    public static List<UUID> select(Announcement announcement, List<Candidate> candidates) {
        List<UUID> chosen = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (reaches(announcement, candidate)) {
                chosen.add(candidate.player());
            }
        }
        return List.copyOf(chosen);
    }

    public static boolean reachesAnyone(Announcement announcement, List<Candidate> candidates) {
        for (Candidate candidate : candidates) {
            if (reaches(announcement, candidate)) {
                return true;
            }
        }
        return false;
    }

    public static boolean reaches(Announcement announcement, Candidate candidate) {
        return !candidate.hidden() && !candidate.server().isEmpty()
                && announcement.covers(candidate.server(), candidate.group())
                && announcement.permits(candidate.permissions());
    }
}
