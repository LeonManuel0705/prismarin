// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.maintenance;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import net.prismarin.api.admin.MaintenanceTarget;
import org.junit.jupiter.api.Test;

class MaintenanceNodesTest {

    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");

    private static boolean open(MaintenanceTarget target, String kind, String server, String group,
                                String... granted) {
        return MaintenanceNodes.open(Set.of(granted)::contains, target, kind, server, group);
    }

    @Test
    void theBypassOpensEverything() {
        assertTrue(open(SERVER, "", "bw-1", "bedwars", "prismarin.maintenance.bypass"));
        assertTrue(open(MaintenanceTarget.NETWORK, "event", null, null, "prismarin.maintenance.bypass"));
        assertFalse(open(SERVER, "event", "bw-1", "bedwars"));
    }

    @Test
    void aKindOpensForItsOwnNodesOnly() {
        assertTrue(open(SERVER, "event", "bw-1", "bedwars", "prismarin.maintenance.join.event"));
        assertFalse(open(SERVER, "update", "bw-1", "bedwars", "prismarin.maintenance.join.event"));
        assertFalse(open(SERVER, "", "bw-1", "bedwars", "prismarin.maintenance.join.",
                "prismarin.maintenance.join..server.bw-1"));
    }

    @Test
    void aServerOrGroupNodeOpensOnlyThere() {
        String server = "prismarin.maintenance.join.event.server.bw-1";
        String group = "prismarin.maintenance.join.event.group.bedwars";
        assertTrue(open(SERVER, "event", "BW-1", "bedwars", server));
        assertFalse(open(SERVER, "event", "bw-2", "bedwars", server));
        assertTrue(open(SERVER, "event", "bw-2", "BedWars", group));
        assertFalse(open(SERVER, "event", "sw-1", "skywars", group));
        assertFalse(open(SERVER, "event", null, null, server, group));
    }

    @Test
    void theWholeNetworkNeedsMoreThanAServerNode() {
        assertFalse(open(MaintenanceTarget.NETWORK, "event", "bw-1", "bedwars",
                "prismarin.maintenance.join.event.server.bw-1", "prismarin.maintenance.join.event.group.bedwars"));
        assertTrue(open(MaintenanceTarget.NETWORK, "event", "bw-1", "bedwars", "prismarin.maintenance.join.event"));
    }
}
