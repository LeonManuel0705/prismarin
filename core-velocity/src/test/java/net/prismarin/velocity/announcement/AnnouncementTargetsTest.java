// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.prismarin.api.announcement.Announcement;
import org.junit.jupiter.api.Test;

class AnnouncementTargetsTest {

    private static final Predicate<String> NOTHING = permission -> false;

    private final UUID lobby = UUID.randomUUID();
    private final UUID premium = UUID.randomUUID();
    private final UUID game = UUID.randomUUID();
    private final UUID hider = UUID.randomUUID();
    private final UUID joining = UUID.randomUUID();

    private final List<AnnouncementTargets.Candidate> candidates = List.of(
            new AnnouncementTargets.Candidate(lobby, "lobby-1", "lobby", NOTHING, false),
            new AnnouncementTargets.Candidate(premium, "lobby-2", "lobby", Set.of("prismarin.premium")::contains,
                    false),
            new AnnouncementTargets.Candidate(game, "bw-1", "bedwars", NOTHING, false),
            new AnnouncementTargets.Candidate(hider, "lobby-1", "lobby", NOTHING, true),
            new AnnouncementTargets.Candidate(joining, "", "", NOTHING, false));

    private static Announcement tip() {
        return Announcement.of("tip", "en", "Tip");
    }

    @Test
    void withoutTargetsEveryPlayerOnAServerIsReached() {
        assertEquals(List.of(lobby, premium, game), AnnouncementTargets.select(tip(), candidates));
    }

    @Test
    void serversAndGroupsNarrowTheAudienceAndAddUp() {
        assertEquals(List.of(lobby, premium), AnnouncementTargets.select(tip().withGroups("Lobby"), candidates));
        assertEquals(List.of(game), AnnouncementTargets.select(tip().withServers("bw-1"), candidates));
        assertEquals(List.of(premium), AnnouncementTargets.select(tip().withServers("LOBBY-2"), candidates));
        assertEquals(List.of(lobby, premium, game), AnnouncementTargets.select(tip().withServers("bw-1")
                .withGroups("lobby"), candidates));
        assertEquals(List.of(), AnnouncementTargets.select(tip().withGroups("skywars"), candidates));
    }

    @Test
    void aPermissionAndItsNegationSplitThePlayers() {
        assertEquals(List.of(premium), AnnouncementTargets.select(tip().withPermission("prismarin.premium"),
                candidates));
        assertEquals(List.of(lobby, game), AnnouncementTargets.select(tip().withPermission("!prismarin.premium"),
                candidates));
        assertEquals(List.of(lobby), AnnouncementTargets.select(tip().withGroups("lobby")
                .withPermission("!prismarin.premium"), candidates));
    }

    @Test
    void playersWhoHideAnnouncementsAndPlayersWithoutServerGetNothing() {
        assertEquals(List.of(lobby), AnnouncementTargets.select(tip().withServers("lobby-1"), candidates));
        List<AnnouncementTargets.Candidate> nobody = List.of(candidates.get(3), candidates.get(4));
        assertFalse(AnnouncementTargets.reachesAnyone(tip(), nobody));
        assertTrue(AnnouncementTargets.reachesAnyone(tip().withServers("bw-1"), candidates));
        assertFalse(AnnouncementTargets.reachesAnyone(tip().withServers("bw-2"), candidates));
    }

    @Test
    void candidatesFillInMissingValues() {
        AnnouncementTargets.Candidate candidate = new AnnouncementTargets.Candidate(lobby, null, null, null, false);

        assertEquals("", candidate.server());
        assertEquals("", candidate.group());
        assertFalse(candidate.permissions().test("anything"));
        assertFalse(AnnouncementTargets.reaches(tip(), candidate));
    }
}
