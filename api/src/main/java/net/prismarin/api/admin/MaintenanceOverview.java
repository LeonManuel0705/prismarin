// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public record MaintenanceOverview(List<MaintenanceWindow> windows) {

    public static final MaintenanceOverview EMPTY = new MaintenanceOverview(List.of());

    private static final Comparator<MaintenanceWindow> BY_END =
            Comparator.comparing(window -> window.end().orElse(Instant.MAX));
    private static final Comparator<MaintenanceWindow> BY_WEIGHT =
            Comparator.comparing(MaintenanceWindow::blockOnly).reversed().thenComparing(BY_END);

    public MaintenanceOverview {
        windows = windows == null ? List.of() : List.copyOf(windows);
    }

    public Optional<MaintenanceWindow> active(MaintenanceTarget target) {
        return windows.stream().filter(window -> window.active() && window.target().equals(target))
                .max(BY_WEIGHT);
    }

    public Optional<MaintenanceWindow> planned(MaintenanceTarget target) {
        return windows.stream().filter(window -> window.planned() && window.target().equals(target))
                .min(Comparator.comparing(MaintenanceWindow::start));
    }

    public Optional<MaintenanceWindow> closing(String server, String group) {
        return covering(server, group).filter(MaintenanceWindow::active).max(BY_WEIGHT);
    }

    public Optional<MaintenanceWindow> next(String server, String group) {
        return covering(server, group).filter(MaintenanceWindow::planned)
                .min(Comparator.comparing(MaintenanceWindow::start));
    }

    public Optional<MaintenanceWindow> closingGroup(String group, Collection<String> servers) {
        Optional<MaintenanceWindow> whole = closing(null, group);
        if (whole.isPresent() || servers.isEmpty()) {
            return whole;
        }
        List<MaintenanceWindow> each = servers.stream().map(server -> closing(server, group))
                .flatMap(Optional::stream).toList();
        return each.size() == servers.size()
                ? each.stream().min(BY_END.thenComparing(MaintenanceWindow::blockOnly)) : Optional.empty();
    }

    private Stream<MaintenanceWindow> covering(String server, String group) {
        return windows.stream().filter(window -> window.covers(server, group));
    }
}
