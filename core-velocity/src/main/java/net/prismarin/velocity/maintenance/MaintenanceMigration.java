// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import org.slf4j.Logger;

final class MaintenanceMigration {

    private final DocumentStore documents;
    private final ProxyConfigStore config;
    private final MaintenanceScope scope;
    private final Clock clock;
    private final Logger logger;

    MaintenanceMigration(DocumentStore documents, ProxyConfigStore config, MaintenanceScope scope, Clock clock,
                         Logger logger) {
        this.documents = documents;
        this.config = config;
        this.scope = scope;
        this.clock = clock;
        this.logger = logger;
    }

    String run() {
        Optional<Boolean> network = scope.network() ? config.legacySwitch() : Optional.empty();
        Optional<Set<MaintenanceTarget>> targets = scope.servers() ? legacyTargets() : Optional.empty();
        boolean closes = network.orElse(false);
        String json = documents.find(MaintenanceStore.COLLECTION, MaintenanceStore.DOCUMENT).orElse(null);
        Document before = MaintenanceCodec.read(json);
        if (before.newer()) {
            return json;
        }
        if (migrate(before.book(), targets, closes) != before.book()) {
            json = documents.update(MaintenanceStore.COLLECTION, MaintenanceStore.DOCUMENT, stored -> {
                Document document = MaintenanceCodec.read(stored);
                MaintenanceBook migrated = migrate(document.book(), targets, closes);
                return migrated == document.book() ? stored : MaintenanceCodec.encode(migrated, document);
            }).orElse(null);
        }
        report(before.book(), MaintenanceCodec.read(json).book(), closes);
        if (network.isPresent()) {
            drop();
        }
        return json;
    }

    MaintenanceBook provisional(MaintenanceBook last) {
        return provisional(last, config::legacySwitch, scope, clock);
    }

    static MaintenanceBook provisional(MaintenanceBook last, Supplier<Optional<Boolean>> legacySwitch,
                                       MaintenanceScope scope, Clock clock) {
        try {
            return scope.network() && legacySwitch.get().orElse(false)
                    ? MaintenancePlan.importNetwork(last, clock.millis()) : last;
        } catch (RuntimeException e) {
            return last;
        }
    }

    private MaintenanceBook migrate(MaintenanceBook book, Optional<Set<MaintenanceTarget>> targets, boolean closes) {
        long now = clock.millis();
        MaintenanceBook migrated = targets.map(found -> MaintenancePlan.importTargets(book, found, now)).orElse(book);
        return closes ? MaintenancePlan.importNetwork(migrated, now) : migrated;
    }

    private Optional<Set<MaintenanceTarget>> legacyTargets() {
        Optional<String> json = documents.find(MaintenanceStore.COLLECTION, MaintenanceStore.LEGACY_DOCUMENT);
        if (json.isEmpty()) {
            return Optional.empty();
        }
        try {
            Set<MaintenanceTarget> targets = new LinkedHashSet<>();
            for (JsonElement element : JsonParser.parseString(json.get()).getAsJsonArray()) {
                MaintenanceTarget.parse(element.getAsString()).ifPresent(targets::add);
            }
            return Optional.of(targets);
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException e) {
            logger.warn("The server maintenance of 1.1 in {}/{} could not be read and was not taken over: {}",
                    MaintenanceStore.COLLECTION, MaintenanceStore.LEGACY_DOCUMENT, e.getMessage());
            return Optional.empty();
        }
    }

    private void report(MaintenanceBook before, MaintenanceBook after, boolean closes) {
        if (after.targetsImported() && !before.targetsImported()) {
            logger.info("Took over the server maintenance of 1.1: {}", after.state().targets());
        }
        if (closes && after.networkDecided()) {
            logger.warn("Ignoring maintenance.enabled: true in proxy.yml, the network was already switched on 1.2."
                    + " It is {} now, see /maintenance status", after.closing(MaintenanceTarget.NETWORK).isPresent()
                    ? "under maintenance" : "open");
        } else if (closes) {
            logger.info("Took over the network maintenance of proxy.yml, it blocks new joins until"
                    + " /maintenance off");
        }
    }

    private void drop() {
        try {
            config.dropLegacySwitch();
            logger.info("Removed maintenance.enabled from proxy.yml, the state is now in the PRISMARIN storage");
        } catch (RuntimeException e) {
            logger.warn("maintenance.enabled could not be removed from proxy.yml: {}", e.getMessage());
        }
    }
}
