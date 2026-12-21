package net.prismarin.velocity.maintenance;

import java.util.Locale;
import java.util.Optional;
import net.prismarin.api.event.PrismarinEvent;

public record MaintenanceTransition(String id, Type type, MaintenanceTarget target, String kind, String reason,
                                    long start, long end, long at, String actor, boolean automatic,
                                    boolean blockOnly) implements PrismarinEvent {

    public enum Type {
        SCHEDULED,
        STARTED,
        EXTENDED,
        ENDED,
        CANCELLED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<Type> byId(String id) {
            for (Type type : values()) {
                if (type.id().equals(id)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    static MaintenanceTransition of(String id, Type type, MaintenanceEntry entry, long at, String actor,
                                    boolean automatic) {
        return new MaintenanceTransition(id, type, entry.target(), entry.kind(), entry.reason(), entry.startAt(),
                entry.endAt(), at, actor, automatic, entry.blockOnly());
    }
}
