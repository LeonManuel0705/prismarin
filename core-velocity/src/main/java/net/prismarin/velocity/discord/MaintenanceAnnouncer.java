package net.prismarin.velocity.discord;

import java.time.Instant;
import java.util.function.Consumer;
import net.prismarin.velocity.maintenance.MaintenanceEntry;
import net.prismarin.velocity.maintenance.MaintenanceTransition;

final class MaintenanceAnnouncer implements Consumer<MaintenanceTransition> {

    private final Consumer<MaintenanceNotice> discord;

    MaintenanceAnnouncer(Consumer<MaintenanceNotice> discord) {
        this.discord = discord;
    }

    @Override
    public void accept(MaintenanceTransition transition) {
        if (!transition.blockOnly()) {
            discord.accept(notice(transition));
        }
    }

    private static MaintenanceNotice notice(MaintenanceTransition transition) {
        return new MaintenanceNotice(transition.id(), MaintenanceNotice.Phase.valueOf(transition.type().name()),
                MaintenanceNotice.Scope.valueOf(transition.target().kind().name()), transition.target().name(),
                transition.kind(), transition.reason(), Instant.ofEpochMilli(transition.start()),
                transition.end() == MaintenanceEntry.OPEN_END ? null : Instant.ofEpochMilli(transition.end()),
                Instant.ofEpochMilli(transition.at()), transition.actor());
    }
}
