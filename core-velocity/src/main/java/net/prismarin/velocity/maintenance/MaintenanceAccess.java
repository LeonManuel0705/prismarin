package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.Player;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.velocity.server.LobbyBalancer;

public final class MaintenanceAccess {

    public static final String BYPASS = "prismarin.maintenance.bypass";
    public static final String JOIN = "prismarin.maintenance.join.";

    private final Supplier<MaintenanceBook> book;
    private final ServerDirectory directory;

    MaintenanceAccess(Supplier<MaintenanceBook> book, ServerDirectory directory) {
        this.book = book;
        this.directory = directory;
    }

    void steer(LobbyBalancer lobbies) {
        lobbies.avoid(this::closed, (player, server) -> !mayJoin(player, server));
    }

    public boolean networkClosed() {
        return book.get().closing(MaintenanceTarget.NETWORK).isPresent();
    }

    public boolean closed(String server) {
        return closing(server).isPresent();
    }

    boolean maintained(String server) {
        return closing(server).filter(MaintenanceEntry::removesPlayers).isPresent();
    }

    Optional<MaintenanceEntry> closing(String server) {
        String group = group(server);
        return book.get().closing().stream()
                .filter(entry -> !entry.target().isNetwork() && entry.target().includes(server, group))
                .max(MaintenanceEntry.BY_WEIGHT);
    }

    public boolean mayJoin(Player player, String server) {
        return closedFor(player, server).isEmpty();
    }

    public Optional<MaintenanceEntry> closedFor(Player player, String server) {
        String group = group(server);
        return book.get().closing().stream()
                .filter(entry -> !entry.target().isNetwork() && entry.target().includes(server, group)
                        && !allowed(player, entry, server))
                .max(MaintenanceEntry.BY_WEIGHT);
    }

    public Optional<MaintenanceEntry> networkClosedFor(Player player) {
        return book.get().closing().stream()
                .filter(entry -> entry.target().isNetwork() && !allowed(player, entry, null))
                .max(MaintenanceEntry.BY_WEIGHT);
    }

    boolean covers(MaintenanceTarget target, String server) {
        return target.isNetwork() || server != null && target.includes(server, group(server));
    }

    boolean allowed(Player player, MaintenanceEntry entry) {
        MaintenanceTarget target = entry.target();
        return switch (target.kind()) {
            case NETWORK -> allowed(player, entry, null, null);
            case SERVER -> allowed(player, entry, target.name());
            case GROUP -> allowed(player, entry, null, target.name());
        };
    }

    boolean allowed(Player player, MaintenanceEntry entry, String server) {
        return allowed(player, entry, server, group(server));
    }

    private boolean allowed(Player player, MaintenanceEntry entry, String server, String group) {
        if (player.hasPermission(BYPASS)) {
            return true;
        }
        if (book.get().access().stream().anyMatch(grant ->
                grant.belongsTo(player.getUniqueId(), player.getUsername()) && grant.opens(entry, server, group))) {
            return true;
        }
        if (entry.kind().isEmpty()) {
            return false;
        }
        String join = JOIN + entry.kind();
        if (player.hasPermission(join)) {
            return true;
        }
        if (entry.target().isNetwork()) {
            return false;
        }
        return server != null && player.hasPermission(join + ".server." + server.toLowerCase(Locale.ROOT))
                || group != null && player.hasPermission(join + ".group." + group.toLowerCase(Locale.ROOT));
    }

    private String group(String server) {
        return server == null ? null : directory.byName(server).map(NetworkServer::group).orElse(null);
    }
}
