// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.velocity.discord.MaintenanceNotice.Phase;
import net.prismarin.velocity.discord.MaintenanceNotice.Scope;
import net.prismarin.velocity.maintenance.MaintenanceTransition;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;
import org.junit.jupiter.api.Test;

class MaintenanceAnnouncerTest {

    private static final long START = 1_000_000L;

    private final List<MaintenanceNotice> sent = new ArrayList<>();
    private final MaintenanceAnnouncer announcer = new MaintenanceAnnouncer(sent::add);

    private static MaintenanceTransition transition(Type type, MaintenanceTarget target, long end, boolean blockOnly) {
        return new MaintenanceTransition("t-" + type.id(), "m-1", type, target, "build", "Update", START, end,
                START + 5L, "Leon", false, blockOnly);
    }

    @Test
    void everyStepKeepsItsIdAndItsDetails() {
        announcer.accept(transition(Type.STARTED, MaintenanceTarget.server("bw-1"), START + 60_000L, false));

        assertEquals(List.of(new MaintenanceNotice("t-started", Phase.STARTED, Scope.SERVER, "bw-1", "build", "Update",
                Instant.ofEpochMilli(START), Instant.ofEpochMilli(START + 60_000L), Instant.ofEpochMilli(START + 5L),
                "Leon")), sent);
    }

    @Test
    void everyTypeAndTargetHasItsPhaseAndScope() {
        for (Type type : Type.values()) {
            announcer.accept(transition(type, MaintenanceTarget.group("bedwars"), 0L, false));
        }
        announcer.accept(transition(Type.ENDED, MaintenanceTarget.NETWORK, 0L, false));

        assertEquals(List.of(Phase.SCHEDULED, Phase.STARTED, Phase.EXTENDED, Phase.ENDED, Phase.CANCELLED,
                Phase.ENDED), sent.stream().map(MaintenanceNotice::phase).toList());
        assertEquals(Scope.GROUP, sent.getFirst().scope());
        assertEquals(Scope.NETWORK, sent.getLast().scope());
    }

    @Test
    void withoutAnEndThereIsNone() {
        announcer.accept(transition(Type.STARTED, MaintenanceTarget.NETWORK, 0L, false));

        assertEquals(null, sent.getFirst().end());
    }

    @Test
    void closuresByPluginsStayOutOfTheChannel() {
        announcer.accept(transition(Type.STARTED, MaintenanceTarget.server("bw-1"), 0L, true));
        announcer.accept(transition(Type.ENDED, MaintenanceTarget.server("bw-1"), 0L, true));

        assertEquals(List.of(), sent);
    }
}
