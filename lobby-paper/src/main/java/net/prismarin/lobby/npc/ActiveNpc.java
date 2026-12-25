// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.prismarin.lobby.action.ItemAction;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;

final class ActiveNpc {

    private final LobbyNpc definition;
    private final boolean external;
    private final Map<LobbyNpcClick, List<ItemAction>> actions;
    private final Map<String, TextDisplay> holograms = new HashMap<>();
    private final Map<String, Component> texts = new HashMap<>();
    private Entity body;
    private LookAt.Angles facing;

    ActiveNpc(LobbyNpc definition, boolean external) {
        this.definition = definition;
        this.external = external;
        this.actions = parse(definition);
    }

    LobbyNpc definition() {
        return definition;
    }

    String id() {
        return definition.id();
    }

    boolean external() {
        return external;
    }

    List<ItemAction> actionsFor(LobbyNpcClick click) {
        List<ItemAction> exact = actions.get(click);
        if (exact != null) {
            return exact;
        }
        return actions.getOrDefault(click.base(), List.of());
    }

    Entity body() {
        return body;
    }

    void body(Entity value) {
        body = value;
    }

    LookAt.Angles facing() {
        return facing;
    }

    void facing(LookAt.Angles value) {
        facing = value;
    }

    LookAt.Angles rest() {
        return new LookAt.Angles(definition.position().yaw(), definition.position().pitch());
    }

    TextDisplay hologram(String language) {
        return holograms.get(language);
    }

    Set<String> languages() {
        return Set.copyOf(holograms.keySet());
    }

    Component text(String language) {
        return texts.get(language);
    }

    void hologram(String language, TextDisplay display, Component text) {
        holograms.put(language, display);
        texts.put(language, text);
    }

    void text(String language, Component text) {
        texts.put(language, text);
    }

    void forgetHologram(String language) {
        holograms.remove(language);
        texts.remove(language);
    }

    List<Entity> entities() {
        List<Entity> entities = new ArrayList<>(holograms.values());
        if (body != null) {
            entities.add(body);
        }
        return entities;
    }

    void clear() {
        holograms.clear();
        texts.clear();
        body = null;
        facing = null;
    }

    static Map<LobbyNpcClick, List<ItemAction>> parse(LobbyNpc definition) {
        Map<LobbyNpcClick, List<ItemAction>> parsed = new EnumMap<>(LobbyNpcClick.class);
        definition.actions().forEach((click, raws) -> parsed.put(click, raws.stream()
                .map(ActiveNpc::action)
                .flatMap(Optional::stream)
                .toList()));
        return parsed;
    }

    private static Optional<ItemAction> action(String raw) {
        try {
            return Optional.of(ItemAction.parse(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
