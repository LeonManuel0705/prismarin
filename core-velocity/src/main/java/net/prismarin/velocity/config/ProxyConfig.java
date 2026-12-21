package net.prismarin.velocity.config;

public record ProxyConfig(String motdLine1, String motdLine2, String maintenanceMotdLine1,
                          String maintenanceMotdLine2, String maintenanceVersionName, int maxPlayers,
                          String lobbyServer) {
}
