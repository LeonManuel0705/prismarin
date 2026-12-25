// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.status;

public record Heartbeat(String serverId, int players, int maxPlayers, double tps, double mspt, long usedMemoryMb,
                        long maxMemoryMb, long uptimeSeconds, String version, long sentAt, String state,
                        String stateText) {
}
