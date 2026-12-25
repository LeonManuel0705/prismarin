// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.google.gson.JsonObject;
import com.velocitypowered.api.proxy.Player;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.prismarin.api.moderation.Punishment;
import net.prismarin.api.moderation.PunishmentType;
import net.prismarin.shared.moderation.PunishmentBus;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.network.PendingCalls;

final class PunishmentNetwork {

    static final long LOOK_MILLIS = 500L;
    static final long KICK_MILLIS = 2_000L;

    private static final String LOOK = "look";
    private static final String SEEN = "seen";
    private static final String KICK = "kick";
    private static final String KICKED = "kicked";
    private static final String EXEMPT = "exempt";
    private static final String VANISHED = "vanished";

    record Sighting(boolean exempt, boolean vanished, String address) {
    }

    private final AdminContext context;
    private final PunishmentBus bus;
    private final PunishmentEnforcer enforcer;
    private final AddressKeys addresses;
    private final Executor executor;
    private final PendingCalls looks = new PendingCalls(LOOK_MILLIS);
    private final PendingCalls kicks = new PendingCalls(KICK_MILLIS);

    PunishmentNetwork(AdminContext context, PunishmentBus bus, PunishmentEnforcer enforcer, AddressKeys addresses,
                      Executor executor) {
        this.context = context;
        this.bus = bus;
        this.enforcer = enforcer;
        this.addresses = addresses;
        this.executor = executor;
    }

    void start() {
        bus.listen(this::received);
    }

    CompletableFuture<Optional<Sighting>> look(UUID player, boolean withAddress) {
        JsonObject question = new JsonObject();
        question.addProperty(PunishmentBus.PLAYER, player.toString());
        question.addProperty(PunishmentBus.ADDRESS, withAddress);
        return ask(looks, LOOK, question).handleAsync((seen, error) -> error != null ? Optional.empty()
                : Optional.of(new Sighting(flag(seen, EXEMPT), flag(seen, VANISHED),
                NetworkCalls.text(seen.get(PunishmentBus.ADDRESS)))), executor);
    }

    // Without an answer this proxy takes the claim itself, so a message that arrives later kicks nobody.
    CompletableFuture<Boolean> kick(Punishment punishment) {
        JsonObject question = new JsonObject();
        question.addProperty(PunishmentBus.PLAYER, punishment.target().toString());
        question.addProperty(PunishmentBus.PUNISHMENT, punishment.id());
        return ask(kicks, KICK, question).handleAsync((answer, error) -> {
            if (error == null) {
                return flag(answer, KICKED);
            }
            bus.claim(punishment.id());
            return false;
        }, executor);
    }

    private CompletableFuture<JsonObject> ask(PendingCalls calls, String op, JsonObject question) {
        PendingCalls.Ticket ticket = calls.open(op);
        question.addProperty("id", ticket.id());
        bus.send(op, question);
        return ticket.future();
    }

    private void received(String op, JsonObject payload) {
        switch (op) {
            case PunishmentBus.ISSUED -> {
                if (flag(payload, PunishmentBus.ADDRESS) || enforcer.concerns(player(payload), type(payload))) {
                    enforcer.enforceStored(punishment(payload), player(payload));
                }
            }
            case PunishmentBus.LIFTED -> enforcer.lifted(punishment(payload), player(payload), type(payload));
            case LOOK -> {
                UUID player = player(payload);
                executor.execute(() -> context.proxy().getPlayer(player).ifPresent(found -> seen(found, payload)));
            }
            case KICK -> kick(payload);
            case SEEN -> NetworkCalls.parseAnswer(payload).ifPresent(answer -> looks.complete(LOOK, answer));
            case KICKED -> NetworkCalls.parseAnswer(payload).ifPresent(answer -> kicks.complete(KICK, answer));
            default -> {
            }
        }
    }

    private void seen(Player player, JsonObject question) {
        JsonObject body = new JsonObject();
        body.addProperty(EXEMPT, player.hasPermission(PunishmentFlow.EXEMPT));
        body.addProperty(VANISHED, context.vanish().vanished(player.getUniqueId()));
        if (flag(question, PunishmentBus.ADDRESS)) {
            body.addProperty(PunishmentBus.ADDRESS, addresses.of(player.getRemoteAddress()).orElse(""));
        }
        bus.answer(SEEN, question, NetworkCalls.answer(NetworkCalls.id(question), body));
    }

    private void kick(JsonObject question) {
        String id = punishment(question);
        UUID player = player(question);
        enforcer.handled(id)
                .or(() -> enforcer.here(player) ? Optional.of(enforcer.enforceStored(id, player)) : Optional.empty())
                .ifPresent(result -> result.thenAccept(kicked -> {
                    JsonObject body = new JsonObject();
                    body.addProperty(KICKED, kicked);
                    bus.answer(KICKED, question, NetworkCalls.answer(NetworkCalls.id(question), body));
                }));
    }

    private static UUID player(JsonObject payload) {
        return UUID.fromString(NetworkCalls.text(payload.get(PunishmentBus.PLAYER)));
    }

    private static String punishment(JsonObject payload) {
        String id = NetworkCalls.text(payload.get(PunishmentBus.PUNISHMENT));
        if (id.isEmpty()) {
            throw new IllegalArgumentException("A punishment message without an id");
        }
        return id;
    }

    private static PunishmentType type(JsonObject payload) {
        return PunishmentType.valueOf(NetworkCalls.text(payload.get(PunishmentBus.TYPE)));
    }

    private static boolean flag(JsonObject payload, String key) {
        return Boolean.parseBoolean(NetworkCalls.text(payload.get(key)));
    }
}
