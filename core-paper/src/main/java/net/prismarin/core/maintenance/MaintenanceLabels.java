// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.maintenance.MaintenanceNodes;
import net.prismarin.shared.network.MaintenanceMirror;
import net.prismarin.shared.text.DurationText;
import net.prismarin.shared.text.LegacyColors;
import net.prismarin.shared.text.LoreWrap;
import org.bukkit.permissions.Permissible;

@Singleton
public final class MaintenanceLabels {

    private final LocaleService locale;
    private final ServerDirectory directory;
    private final Supplier<MaintenanceOverview> maintenance;
    private final Clock clock;

    @Inject
    public MaintenanceLabels(LocaleService locale, ServerDirectory directory, MaintenanceMirror mirror) {
        this(locale, directory, mirror::current, Clock.systemUTC());
    }

    MaintenanceLabels(LocaleService locale, ServerDirectory directory, Supplier<MaintenanceOverview> maintenance,
                      Clock clock) {
        this.locale = locale;
        this.directory = directory;
        this.maintenance = maintenance;
        this.clock = clock;
    }

    public Optional<Component> server(Locale target, NetworkServer server) {
        return announced().closing(server.name(), server.group()).map(window -> state(target, window));
    }

    public Optional<Component> group(Locale target, String group) {
        return announced().closingGroup(group, members(group)).map(window -> state(target, window));
    }

    public List<Component> card(Locale target, NetworkServer server, Permissible viewer) {
        MaintenanceOverview announced = announced();
        Optional<MaintenanceWindow> active = announced.closing(server.name(), server.group());
        Optional<MaintenanceWindow> shown = active.or(() -> announced.next(server.name(), server.group()));
        if (shown.isEmpty()) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>();
        lines.add(state(target, shown.get()));
        String reason = LegacyColors.strip(shown.get().reason()).strip();
        if (!reason.isEmpty()) {
            lines.addAll(LoreWrap.wrap(locale.render("maintenance.reason", target,
                    Placeholder.unparsed("reason", reason)), LoreWrap.WIDTH));
        }
        if (active.isPresent() && mayJoin(viewer, server)) {
            lines.add(locale.render("maintenance.access", target));
        }
        lines.add(Component.empty());
        return lines;
    }

    public Optional<Component> placeholder(Locale target, String name) {
        MaintenanceOverview announced = announced();
        Optional<NetworkServer> server = directory.byName(name);
        Optional<MaintenanceWindow> window;
        if (name.isEmpty()) {
            window = announced.active(MaintenanceTarget.NETWORK)
                    .or(() -> announced.planned(MaintenanceTarget.NETWORK));
        } else if (server.isPresent()) {
            window = announced.closing(server.get().name(), server.get().group())
                    .or(() -> announced.next(server.get().name(), server.get().group()));
        } else if (directory.group(name).isPresent() || !members(name).isEmpty()) {
            window = announced.closingGroup(name, members(name)).or(() -> announced.next(null, name));
        } else {
            return Optional.empty();
        }
        return Optional.of(window.map(found -> state(target, found)).orElse(Component.empty()));
    }

    private Component state(Locale target, MaintenanceWindow window) {
        if (window.planned()) {
            return locale.render("maintenance.planned", target, Placeholder.unparsed("left",
                    DurationText.formatAfterIn(minutes(window.startsIn(clock.instant())), units(target))));
        }
        return window.left(clock.instant()).map(left -> locale.render("maintenance.active-left", target,
                        Placeholder.unparsed("left", DurationText.format(minutes(left), units(target)))))
                .orElseGet(() -> locale.render("maintenance.active", target));
    }

    private static long minutes(Duration left) {
        return DurationText.roundedToMinutes(left.toMillis());
    }

    private Function<String, String> units(Locale target) {
        return key -> locale.raw("maintenance.time." + key, target);
    }

    // An operator has every permission here, but the proxy only knows those that were given.
    private boolean mayJoin(Permissible viewer, NetworkServer server) {
        return maintenance.get().windows().stream()
                .filter(window -> window.active() && window.covers(server.name(), server.group()))
                .allMatch(window -> MaintenanceNodes.open(
                        node -> viewer.isPermissionSet(node) && viewer.hasPermission(node), window.target(),
                        window.kind(), server.name(), server.group()));
    }

    private MaintenanceOverview announced() {
        return new MaintenanceOverview(maintenance.get().windows().stream().filter(window -> !window.blockOnly())
                .toList());
    }

    private List<String> members(String group) {
        return directory.byGroup(group).stream().map(NetworkServer::name).toList();
    }
}
