// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenancePhase;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;

public final class MaintenanceWire {

    public static final String CHANNEL = "prismarin:maintenance-news";
    public static final String PHASE = "maintenance-phase";
    public static final String VIEW = "maintenance-view";
    public static final String QUERY = "maintenance-query";
    public static final String LOOK = "maintenance-look";
    private static final int VIEW_BUDGET = NetworkCalls.BODY_BUDGET;

    private MaintenanceWire() {
        throw new AssertionError();
    }

    public static boolean handles(JsonObject message) {
        String event = event(message);
        return PHASE.equals(event) || VIEW.equals(event) || LOOK.equals(event);
    }

    public static String event(JsonObject message) {
        return NetworkCalls.text(message.get("event"));
    }

    public static JsonObject query() {
        return message(QUERY);
    }

    public static JsonObject look() {
        return message(LOOK);
    }

    public static JsonObject phase(MaintenancePhaseEvent event, long now) {
        JsonObject message = message(PHASE);
        message.addProperty("id", event.id());
        message.addProperty("maintenance-id", event.maintenanceId());
        message.addProperty("phase", event.phase().id());
        message.addProperty("target", event.target().id());
        message.addProperty("kind", event.kind());
        message.addProperty("reason", event.reason());
        times(message, event.start(), event.end(), now);
        message.addProperty("age", now - event.at().toEpochMilli());
        message.addProperty("actor", event.actor());
        message.addProperty("automatic", event.automatic());
        message.addProperty("block-only", event.blockOnly());
        return message;
    }

    public static Optional<MaintenancePhaseEvent> phase(JsonObject message, long now) {
        Optional<MaintenancePhase> phase = MaintenancePhase.byId(NetworkCalls.text(message.get("phase")));
        Optional<MaintenanceTarget> target = MaintenanceTarget.parse(NetworkCalls.text(message.get("target")));
        if (phase.isEmpty() || target.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MaintenancePhaseEvent(ApiJson.string(message, "id"),
                ApiJson.stringOr(message, "maintenance-id", ""), phase.get(), target.get(),
                ApiJson.stringOr(message, "kind", ""), ApiJson.stringOr(message, "reason", ""),
                start(message, now), end(message, now),
                Instant.ofEpochMilli(now - ApiJson.longNumber(message, "age", 0L)),
                ApiJson.stringOr(message, "actor", ""), ApiJson.flag(message, "automatic"),
                ApiJson.flag(message, "block-only")));
    }

    public static JsonObject view(MaintenanceView view, long now) {
        JsonObject message = message(VIEW);
        message.addProperty("proxy", view.proxy());
        message.addProperty("shared", view.shared());
        message.addProperty("revision", view.revision());
        overview(message, view.overview(), now);
        return message;
    }

    public static MaintenanceView view(JsonObject message, long now) {
        return new MaintenanceView(ApiJson.string(message, "proxy"), ApiJson.flag(message, "shared"),
                ApiJson.longNumber(message, "revision", 0L), overview(message, now));
    }

    public static JsonObject overview(JsonObject body, MaintenanceOverview overview, long now) {
        JsonArray all = new JsonArray();
        overview.windows().forEach(window -> all.add(window(window, now)));
        JsonArray kept = NetworkCalls.within(all, VIEW_BUDGET);
        body.add("windows", kept);
        body.addProperty("truncated", kept.size() < all.size());
        return body;
    }

    public static MaintenanceOverview overview(JsonObject body, long now) {
        if (!(body.get("windows") instanceof JsonArray items)) {
            return MaintenanceOverview.EMPTY;
        }
        List<MaintenanceWindow> windows = new ArrayList<>();
        for (JsonElement item : items) {
            if (item instanceof JsonObject window) {
                window(window, now).ifPresent(windows::add);
            }
        }
        return new MaintenanceOverview(windows);
    }

    private static JsonObject window(MaintenanceWindow window, long now) {
        JsonObject item = new JsonObject();
        item.addProperty("id", window.id());
        item.addProperty("target", window.target().id());
        item.addProperty("kind", window.kind());
        item.addProperty("reason", window.reason());
        item.addProperty("actor", window.actor());
        item.addProperty("active", window.active());
        item.addProperty("block-only", window.blockOnly());
        times(item, window.start(), window.end(), now);
        return item;
    }

    private static Optional<MaintenanceWindow> window(JsonObject item, long now) {
        try {
            return MaintenanceTarget.parse(NetworkCalls.text(item.get("target"))).map(target ->
                    new MaintenanceWindow(ApiJson.string(item, "id"), target, ApiJson.stringOr(item, "kind", ""),
                            ApiJson.stringOr(item, "reason", ""), start(item, now), end(item, now),
                            ApiJson.stringOr(item, "actor", ""), ApiJson.flag(item, "active"),
                            ApiJson.flag(item, "block-only")));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static void times(JsonObject item, Instant start, Optional<Instant> end, long now) {
        item.addProperty("starts-in", start.toEpochMilli() - now);
        end.ifPresent(until -> item.addProperty("ends-in", until.toEpochMilli() - now));
    }

    private static Instant start(JsonObject item, long now) {
        return Instant.ofEpochMilli(now + ApiJson.longNumber(item, "starts-in", 0L));
    }

    private static Optional<Instant> end(JsonObject item, long now) {
        return item.has("ends-in") ? Optional.of(Instant.ofEpochMilli(now + ApiJson.longNumber(item, "ends-in", 0L)))
                : Optional.empty();
    }

    private static JsonObject message(String event) {
        JsonObject message = new JsonObject();
        message.addProperty("type", NetworkCalls.EVENT);
        message.addProperty("uuid", NetworkCalls.NOBODY.toString());
        message.addProperty("event", event);
        return message;
    }
}
