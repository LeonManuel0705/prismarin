// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.messaging;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public interface MessageBus {

    void publish(String channel, String payloadJson);

    default CompletableFuture<Boolean> claim(String key, Duration hold) {
        return CompletableFuture.completedFuture(true);
    }

    void subscribe(String channel, Consumer<NetworkMessage> handler);

    void close();

    String serverId();
}
