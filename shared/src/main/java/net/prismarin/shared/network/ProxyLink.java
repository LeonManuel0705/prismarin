// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonObject;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

@FunctionalInterface
public interface ProxyLink {

    CompletableFuture<JsonObject> call(NetworkCalls.Action action, JsonObject body, UUID avoid);

    default CompletableFuture<JsonObject> call(NetworkCalls.Action action, JsonObject body) {
        return call(action, body, null);
    }

    default CompletableFuture<JsonObject> callAs(UUID carrier, NetworkCalls.Action action, JsonObject body) {
        return callAs(carrier, action, body, null);
    }

    default CompletableFuture<JsonObject> callAs(UUID carrier, NetworkCalls.Action action, JsonObject body,
                                                 UUID avoid) {
        return call(action, body, avoid);
    }

    static <T> CompletableFuture<T> orNoRoute(CompletableFuture<T> remote, Supplier<CompletableFuture<T>> fallback) {
        return remote.exceptionallyCompose(error -> noRoute(error) ? fallback.get()
                : CompletableFuture.failedFuture(error));
    }

    static boolean noRoute(Throwable error) {
        return cause(error) instanceof NoRouteException;
    }

    static boolean carrierLeft(Throwable error) {
        return cause(error) instanceof CarrierLeftException;
    }

    private static Throwable cause(Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }
}
