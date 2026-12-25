// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.prismarin.api.messaging.MessageBus;

final class FakeRedis {

    private final Map<String, Instant> held = new ConcurrentHashMap<>();
    private final List<Runnable> waiting = new CopyOnWriteArrayList<>();
    private final MessageBus bus = mock(MessageBus.class);
    private final Clock clock;
    private volatile boolean unreachable;

    FakeRedis(Clock clock) {
        this.clock = clock;
        when(bus.claim(anyString(), any())).thenAnswer(call -> {
            CompletableFuture<Boolean> answer = new CompletableFuture<>();
            Runnable command = () -> answer.complete(set(call.getArgument(0), call.getArgument(1)));
            if (unreachable) {
                waiting.add(command);
            } else {
                command.run();
            }
            return answer;
        });
    }

    private boolean set(String key, Duration hold) {
        Instant now = clock.instant();
        boolean[] won = new boolean[1];
        held.compute(key, (name, until) -> {
            won[0] = until == null || !until.isAfter(now);
            return won[0] ? now.plus(hold) : until;
        });
        return won[0];
    }

    MessageBus bus() {
        return bus;
    }

    Set<String> keys() {
        return held.keySet();
    }

    void disconnect() {
        unreachable = true;
    }

    void reconnect() {
        unreachable = false;
        waiting.forEach(Runnable::run);
        waiting.clear();
    }
}
