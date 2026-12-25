// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.skin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AccountIds {

    static final String LOOKUP = "https://api.mojang.com/users/profiles/minecraft/";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"(\\p{XDigit}{16})(\\p{XDigit}{16})\"");
    private static final int OK = 200;
    private static final int HEX = 16;

    private final Function<URI, CompletableFuture<String>> fetcher;

    AccountIds(Function<URI, CompletableFuture<String>> fetcher) {
        this.fetcher = fetcher;
    }

    public static AccountIds mojang() {
        return Mojang.IDS;
    }

    public CompletableFuture<Optional<UUID>> find(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return fetcher.apply(URI.create(LOOKUP + name)).thenApply(AccountIds::parse)
                .exceptionally(error -> Optional.empty());
    }

    private static Optional<UUID> parse(String body) {
        Matcher id = ID.matcher(body);
        return id.find() ? Optional.of(new UUID(Long.parseUnsignedLong(id.group(1), HEX),
                Long.parseUnsignedLong(id.group(2), HEX))) : Optional.empty();
    }

    private static final class Mojang {

        private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        private static final AccountIds IDS = new AccountIds(uri -> CLIENT.sendAsync(HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> response.statusCode() == OK ? response.body() : ""));
    }
}
