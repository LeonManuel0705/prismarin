// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.messaging.NetworkMessage;

final class SharedBus {

    private final Map<String, List<Consumer<NetworkMessage>>> subscribers = new HashMap<>();
    private final Set<String> claims = new HashSet<>();
    private final List<String> sent = new ArrayList<>();
    private final List<Runnable> held = new ArrayList<>();
    private Predicate<String> holds = payload -> false;
    private int copies = 1;
    private Function<Boolean, CompletableFuture<Boolean>> claimAnswer = CompletableFuture::completedFuture;

    MessageBus connect(String serverId) {
        return new MessageBus() {
            @Override
            public void publish(String channel, String payloadJson) {
                sent.add(payloadJson);
                NetworkMessage message = new NetworkMessage(UUID.randomUUID().toString(), channel, serverId, 0L,
                        payloadJson);
                for (int copy = 0; copy < copies; copy++) {
                    if (holds.test(payloadJson)) {
                        held.add(() -> deliver(message));
                    } else {
                        deliver(message);
                    }
                }
            }

            @Override
            public CompletableFuture<Boolean> claim(String key, Duration hold) {
                return claimAnswer.apply(claims.add(key));
            }

            @Override
            public void subscribe(String channel, Consumer<NetworkMessage> handler) {
                subscribers.computeIfAbsent(channel, name -> new ArrayList<>()).add(handler);
            }

            @Override
            public void close() {
            }

            @Override
            public String serverId() {
                return serverId;
            }
        };
    }

    private void deliver(NetworkMessage message) {
        List.copyOf(subscribers.getOrDefault(message.channel(), List.of()))
                .forEach(handler -> handler.accept(message));
    }

    List<String> sent() {
        return sent;
    }

    void answerClaims(Function<Boolean, CompletableFuture<Boolean>> answer) {
        claimAnswer = answer;
    }

    void deliverEachMessage(int times) {
        copies = times;
    }

    void hold(String... ops) {
        holds = payload -> Set.of(ops).stream().anyMatch(op -> payload.contains("\"op\":\"" + op + "\""));
    }

    void release() {
        holds = payload -> false;
        List<Runnable> late = List.copyOf(held);
        held.clear();
        late.forEach(Runnable::run);
    }

    void releaseReversed() {
        Collections.reverse(held);
        release();
    }
}
