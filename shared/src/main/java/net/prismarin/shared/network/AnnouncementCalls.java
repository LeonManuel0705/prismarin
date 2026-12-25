// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.announcement.AnnouncementEndpoint;

public final class AnnouncementCalls {

    public static final String OFF = "announcements are off on the proxy";

    private final ProxyLink link;

    public AnnouncementCalls(ProxyLink link) {
        this.link = Objects.requireNonNull(link, "link");
    }

    public CompletableFuture<AnnouncementEndpoint.Choice> choice(UUID player) {
        return link.callAs(player, NetworkCalls.Action.ANNOUNCEMENT_CHOICE, body(player))
                .thenApply(AnnouncementCalls::choice)
                .exceptionally(error -> AnnouncementEndpoint.Choice.UNAVAILABLE);
    }

    public CompletableFuture<AnnouncementEndpoint.Choice> choose(UUID player, boolean hidden) {
        JsonObject body = body(player);
        body.addProperty("hidden", hidden);
        return link.callAs(player, NetworkCalls.Action.ANNOUNCEMENT_CHOOSE, body).thenApply(AnnouncementCalls::choice);
    }

    public static CompletableFuture<JsonObject> dispatch(AnnouncementEndpoint endpoint, NetworkCalls.Action action,
                                                         JsonObject body) {
        UUID player = ApiJson.uuid(body, "player");
        return switch (action) {
            case ANNOUNCEMENT_CHOICE -> endpoint.choice(player).thenApply(AnnouncementCalls::encode);
            case ANNOUNCEMENT_CHOOSE -> endpoint.choose(player, ApiJson.flag(body, "hidden"))
                    .thenApply(AnnouncementCalls::encode);
            default -> throw new IllegalArgumentException("no announcement call");
        };
    }

    static JsonObject encode(AnnouncementEndpoint.Choice choice) {
        JsonObject answer = new JsonObject();
        answer.addProperty("allowed", choice.allowed());
        answer.addProperty("hidden", choice.hidden());
        return answer;
    }

    static AnnouncementEndpoint.Choice choice(JsonObject answer) {
        return new AnnouncementEndpoint.Choice(flag(answer.get("allowed")), flag(answer.get("hidden")));
    }

    private static boolean flag(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()
                && element.getAsBoolean();
    }

    private static JsonObject body(UUID player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", Objects.requireNonNull(player, "player").toString());
        return body;
    }
}
