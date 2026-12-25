// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.World;

public record LobbyNpc(String id, Position position, String group, String name, Skin skin, String entity, String pose,
                       boolean lookAtPlayers, Map<String, String> equipment, Map<String, List<String>> lines,
                       Map<LobbyNpcClick, List<String>> actions) {

    public static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");
    public static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}(-[a-z0-9]{1,8})*");
    public static final String EVERY_LANGUAGE = "";

    public record Position(String world, double x, double y, double z, float yaw, float pitch) {

        public Position {
            if (world == null || world.isBlank()) {
                throw new IllegalArgumentException("an NPC needs a world");
            }
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(yaw)
                    || !Float.isFinite(pitch)) {
                throw new IllegalArgumentException("the position of an NPC must be finite");
            }
            world = world.strip();
            pitch = Math.clamp(pitch, -90.0f, 90.0f);
        }

        public static Position of(Location location) {
            Objects.requireNonNull(location, "location");
            World world = location.getWorld();
            if (world == null) {
                throw new IllegalArgumentException("the location has no world");
            }
            return new Position(world.getName(), location.getX(), location.getY(), location.getZ(),
                    location.getYaw(), location.getPitch());
        }

        public int chunkX() {
            return (int) Math.floor(x) >> 4;
        }

        public int chunkZ() {
            return (int) Math.floor(z) >> 4;
        }
    }

    public record Skin(String player, String value, String signature) {

        public static final Skin NONE = new Skin("", "", "");

        public Skin {
            player = player == null ? "" : player.strip();
            value = value == null ? "" : value.strip();
            signature = signature == null ? "" : signature.strip();
        }

        public static Skin of(String value, String signature) {
            return new Skin("", value, signature);
        }

        public static Skin player(String name) {
            return new Skin(name, "", "");
        }

        public boolean present() {
            return !value.isEmpty();
        }

        public boolean pending() {
            return value.isEmpty() && !player.isEmpty();
        }
    }

    public LobbyNpc {
        if (!validId(id)) {
            throw new IllegalArgumentException("'" + id + "' is no NPC id, use " + ID.pattern());
        }
        id = id.toLowerCase(Locale.ROOT);
        Objects.requireNonNull(position, "position");
        group = group(group);
        name = name == null ? "" : name.strip();
        skin = skin == null ? Skin.NONE : skin;
        entity = entity == null ? "" : entity.strip().toLowerCase(Locale.ROOT);
        pose = pose == null ? "" : pose.strip().toLowerCase(Locale.ROOT);
        equipment = equipment(equipment);
        lines = lines(lines);
        actions = actions(actions);
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id.toLowerCase(Locale.ROOT)).matches();
    }

    public static LobbyNpc of(String id, Position position) {
        return new LobbyNpc(id, position, "", "", Skin.NONE, "", "", true, Map.of(), Map.of(), Map.of());
    }

    public static LobbyNpc at(String id, Location location) {
        return of(id, Position.of(location));
    }

    public static String language(String tag) {
        String normalized = tag == null ? "" : tag.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        if (!normalized.isEmpty() && !LANGUAGE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("'" + tag + "' is no language tag such as de or en-us");
        }
        return normalized;
    }

    public boolean hasGroup() {
        return !group.isEmpty();
    }

    public List<String> actionsFor(LobbyNpcClick click) {
        List<String> exact = actions.get(click);
        if (exact != null) {
            return exact;
        }
        return actions.getOrDefault(click.base(), List.of());
    }

    public LobbyNpc withPosition(Position target) {
        return new LobbyNpc(id, target, group, name, skin, entity, pose, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withLocation(Location location) {
        return withPosition(Position.of(location));
    }

    public LobbyNpc withGroup(String value) {
        return new LobbyNpc(id, position, value, name, skin, entity, pose, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withName(String value) {
        return new LobbyNpc(id, position, group, value, skin, entity, pose, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withSkin(Skin value) {
        return new LobbyNpc(id, position, group, name, value, entity, pose, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withEntity(String value) {
        return new LobbyNpc(id, position, group, name, skin, value, pose, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withPose(String value) {
        return new LobbyNpc(id, position, group, name, skin, entity, value, lookAtPlayers, equipment, lines, actions);
    }

    public LobbyNpc withLookAtPlayers(boolean value) {
        return new LobbyNpc(id, position, group, name, skin, entity, pose, value, equipment, lines, actions);
    }

    public LobbyNpc withEquipment(String slot, String material) {
        Map<String, String> copy = new LinkedHashMap<>(equipment);
        String key = Objects.requireNonNull(slot, "slot").strip().toLowerCase(Locale.ROOT);
        if (material == null || material.isBlank()) {
            copy.remove(key);
        } else {
            copy.put(key, material);
        }
        return new LobbyNpc(id, position, group, name, skin, entity, pose, lookAtPlayers, copy, lines, actions);
    }

    public LobbyNpc withLines(List<String> value) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (value != null && !value.isEmpty()) {
            copy.put(EVERY_LANGUAGE, value);
        }
        return new LobbyNpc(id, position, group, name, skin, entity, pose, lookAtPlayers, equipment, copy, actions);
    }

    public LobbyNpc withLines(String language, List<String> value) {
        Map<String, List<String>> copy = new LinkedHashMap<>(lines);
        String key = language(language);
        if (value == null || value.isEmpty()) {
            copy.remove(key);
        } else {
            copy.put(key, value);
        }
        return new LobbyNpc(id, position, group, name, skin, entity, pose, lookAtPlayers, equipment, copy, actions);
    }

    public LobbyNpc withActions(LobbyNpcClick click, List<String> value) {
        Map<LobbyNpcClick, List<String>> copy = new EnumMap<>(LobbyNpcClick.class);
        copy.putAll(actions);
        if (value == null || value.isEmpty()) {
            copy.remove(Objects.requireNonNull(click, "click"));
        } else {
            copy.put(Objects.requireNonNull(click, "click"), value);
        }
        return new LobbyNpc(id, position, group, name, skin, entity, pose, lookAtPlayers, equipment, lines, copy);
    }

    private static String group(String value) {
        String normalized = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (normalized.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("'" + value + "' is no group name");
        }
        return normalized;
    }

    private static Map<String, String> equipment(Map<String, String> value) {
        Map<String, String> copy = new LinkedHashMap<>();
        if (value != null) {
            value.forEach((slot, material) -> {
                if (slot != null && material != null && !slot.isBlank() && !material.isBlank()) {
                    copy.put(slot.strip().toLowerCase(Locale.ROOT), material.strip());
                }
            });
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<String, List<String>> lines(Map<String, List<String>> value) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (value != null) {
            value.forEach((language, list) -> {
                if (list != null && !list.isEmpty()) {
                    copy.put(language(language), List.copyOf(list));
                }
            });
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<LobbyNpcClick, List<String>> actions(Map<LobbyNpcClick, List<String>> value) {
        Map<LobbyNpcClick, List<String>> copy = new EnumMap<>(LobbyNpcClick.class);
        if (value != null) {
            value.forEach((click, list) -> {
                if (click != null && list != null && !list.isEmpty()) {
                    copy.put(click, List.copyOf(list));
                }
            });
        }
        return Collections.unmodifiableMap(copy);
    }
}
