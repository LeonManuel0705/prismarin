// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.config;

public record ProxyConfig(String motdLine1, String motdLine2, String maintenanceMotdLine1,
                          String maintenanceMotdLine2, String maintenanceVersionName, int maxPlayers,
                          String lobbyServer) {
}
