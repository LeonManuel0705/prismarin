// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.moderation;

import com.google.gson.Gson;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentIssuedEvent;
import net.prismarin.api.moderation.PunishmentRequest;
import net.prismarin.api.moderation.PunishmentRevokedEvent;
import net.prismarin.api.moderation.PunishmentService;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.storage.DocumentStore;

public final class DocumentPunishmentService implements PunishmentService {

    static final String COLLECTION = "punishments";
    private static final String ID_ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final String ADDRESS_FIELD = "addressHash";

    private final DocumentStore documents;
    private final Executor executor;
    private final EventBus events;
    private final Clock clock;
    private final Gson gson = new Gson();
    private final SecureRandom random = new SecureRandom();

    public DocumentPunishmentService(DocumentStore documents, Executor executor, EventBus events, Clock clock) {
        this.documents = documents;
        this.executor = executor;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public CompletableFuture<Punishment> punish(UUID target, String targetName, PunishmentType type, String reason,
                                                String actor, Duration duration) {
        return punish(PunishmentRequest.of(target, targetName, type, reason, actor, duration));
    }

    @Override
    public CompletableFuture<Punishment> punish(PunishmentRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            long now = clock.millis();
            PunishmentType type = request.type();
            String id = newId();
            List<Punishment> replaced = type.lasting() ? load(request.target()).stream()
                    .filter(existing -> existing.type() == type && existing.inForce(now))
                    .toList() : List.of();
            long expires = type.lasting() && request.duration() != null ? Durations.after(now, request.duration()) : 0L;
            Punishment punishment = new Punishment(id, request.target(), request.targetName(), type, request.reason(),
                    request.actor(), now, expires, type.lasting(), "", 0L, request.template(), request.note(),
                    type == PunishmentType.BAN ? request.addressHash() : "", "", "");
            // The new one is stored first: when the storage fails in between, the old one still holds.
            store(punishment);
            replaced.forEach(existing -> store(existing.replace(request.actor(), now, id)));
            events.publish(new PunishmentIssuedEvent(punishment));
            return punishment;
        }, executor);
    }

    @Override
    public CompletableFuture<Optional<Punishment>> active(UUID target, PunishmentType type) {
        return CompletableFuture.supplyAsync(() -> {
            long now = clock.millis();
            return load(target).stream()
                    .filter(punishment -> punishment.type() == type && punishment.inForce(now))
                    .max(Comparator.comparingLong(Punishment::createdAt));
        }, executor);
    }

    @Override
    public CompletableFuture<Optional<Punishment>> activeForAddress(String addressHash) {
        if (addressHash == null || addressHash.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.supplyAsync(() -> {
            long now = clock.millis();
            return documents.findBy(COLLECTION, ADDRESS_FIELD, addressHash).stream()
                    .map(json -> gson.fromJson(json, Punishment.class))
                    .filter(punishment -> punishment.type() == PunishmentType.BAN && punishment.inForce(now)
                            && addressHash.equals(punishment.addressHash()))
                    .max(Comparator.comparingLong(Punishment::createdAt));
        }, executor);
    }

    @Override
    public CompletableFuture<List<Punishment>> history(UUID target) {
        return CompletableFuture.supplyAsync(() -> load(target).stream()
                .sorted(Comparator.comparingLong(Punishment::createdAt).reversed())
                .toList(), executor);
    }

    @Override
    public CompletableFuture<List<Punishment>> inForce(PunishmentType type) {
        return CompletableFuture.supplyAsync(() -> {
            long now = clock.millis();
            return documents.findBy(COLLECTION, "type", type.name()).stream()
                    .map(json -> gson.fromJson(json, Punishment.class))
                    .filter(punishment -> punishment.type() == type && punishment.inForce(now))
                    .sorted(Comparator.comparingLong(Punishment::createdAt).reversed())
                    .toList();
        }, executor);
    }

    @Override
    public CompletableFuture<Optional<Punishment>> revoke(UUID target, PunishmentType type, String actor) {
        return revoke(target, type, actor, "");
    }

    @Override
    public CompletableFuture<Optional<Punishment>> revoke(UUID target, PunishmentType type, String actor,
                                                          String reason) {
        return CompletableFuture.supplyAsync(() -> {
            long now = clock.millis();
            Optional<Punishment> revoked = Optional.empty();
            for (Punishment punishment : load(target)) {
                if (punishment.type() == type && punishment.inForce(now)) {
                    Punishment updated = punishment.revoke(actor, now, reason);
                    store(updated);
                    revoked = Optional.of(updated);
                }
            }
            revoked.ifPresent(punishment -> events.publish(new PunishmentRevokedEvent(punishment)));
            return revoked;
        }, executor);
    }

    private List<Punishment> load(UUID target) {
        return documents.findBy(COLLECTION, "target", target.toString()).stream()
                .map(json -> gson.fromJson(json, Punishment.class))
                .toList();
    }

    private void store(Punishment punishment) {
        documents.save(COLLECTION, punishment.id(), gson.toJson(punishment));
    }

    private String newId() {
        StringBuilder id = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            id.append(ID_ALPHABET.charAt(random.nextInt(ID_ALPHABET.length())));
        }
        return id.toString();
    }
}
