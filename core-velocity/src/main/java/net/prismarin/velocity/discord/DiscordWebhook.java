// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

public record DiscordWebhook(String name, URI uri, String fingerprint) {

    static final String HIDDEN = "[webhook]";
    private static final int FINGERPRINT_LENGTH = 16;
    private static final int MIN_SECRET_LENGTH = 8;
    private static final String WAIT = "wait=";

    public DiscordWebhook {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(fingerprint, "fingerprint");
    }

    public static boolean secure(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
    }

    static Optional<DiscordWebhook> parse(String name, String url, Predicate<URI> endpoint) {
        String text = url.strip();
        try {
            URI uri = new URI(text);
            return endpoint.test(uri) ? Optional.of(new DiscordWebhook(name, uri, fingerprint(text)))
                    : Optional.empty();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    URI confirmed() {
        String query = uri.getRawQuery();
        if (query != null && query.contains(WAIT)) {
            return uri;
        }
        String text = uri.toString();
        int fragment = text.indexOf('#');
        String base = fragment < 0 ? text : text.substring(0, fragment);
        return URI.create(base + (query == null ? "?" : "&") + WAIT + "true");
    }

    String redact(String text) {
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        String token = path.substring(path.lastIndexOf('/') + 1);
        String redacted = text.replace(uri.toString(), HIDDEN);
        if (path.length() >= MIN_SECRET_LENGTH) {
            redacted = redacted.replace(path, HIDDEN);
        }
        return token.length() >= MIN_SECRET_LENGTH ? redacted.replace(token, HIDDEN) : redacted;
    }

    @Override
    public String toString() {
        return "DiscordWebhook[" + name + "]";
    }

    private static String fingerprint(String url) {
        return sha256(url).substring(0, FINGERPRINT_LENGTH);
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
