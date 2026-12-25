// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class CommandReports {

    public static final String QUERY = "command-owners-query";
    public static final String REPORT = "command-owners";
    public static final int MAX_LABELS = 64;

    private static final Pattern LABEL = Pattern.compile("[a-z0-9_-]{1,32}");

    private CommandReports() {
        throw new AssertionError();
    }

    public static JsonObject query(UUID player, Collection<String> labels) {
        return message(QUERY, player, labels);
    }

    public static JsonObject report(UUID player, Collection<String> labels) {
        return message(REPORT, player, labels);
    }

    public static Set<String> labels(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            return Set.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonElement item : element.getAsJsonArray()) {
            if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                values.add(item.getAsString());
            }
            if (values.size() >= MAX_LABELS * 2) {
                break;
            }
        }
        return labels(values);
    }

    public static Set<String> labels(Collection<String> values) {
        Set<String> labels = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String label = value.toLowerCase(Locale.ROOT);
            if (LABEL.matcher(label).matches()) {
                labels.add(label);
            }
            if (labels.size() >= MAX_LABELS) {
                break;
            }
        }
        return Set.copyOf(labels);
    }

    private static JsonObject message(String type, UUID player, Collection<String> labels) {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        message.addProperty("uuid", player.toString());
        JsonArray array = new JsonArray();
        labels(labels).stream().sorted().forEach(array::add);
        message.add("labels", array);
        return message;
    }
}
