// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class NpcBodyType {

    public static final String MANNEQUIN = "mannequin";
    public static final String ARMOR_STAND = "armor_stand";

    private static final String NAMESPACE = "minecraft:";
    private static final Pattern TYPE = Pattern.compile("[a-z0-9_]{1,64}");

    private static final Map<String, String> POSES = Map.ofEntries(
            Map.entry("standing", "STANDING"),
            Map.entry("crouching", "SNEAKING"),
            Map.entry("sneaking", "SNEAKING"),
            Map.entry("swimming", "SWIMMING"),
            Map.entry("fall_flying", "FALL_FLYING"),
            Map.entry("gliding", "FALL_FLYING"),
            Map.entry("sleeping", "SLEEPING"));

    private static final Map<String, String> SLOTS = Map.ofEntries(
            Map.entry("head", "HEAD"),
            Map.entry("helmet", "HEAD"),
            Map.entry("chest", "CHEST"),
            Map.entry("chestplate", "CHEST"),
            Map.entry("legs", "LEGS"),
            Map.entry("leggings", "LEGS"),
            Map.entry("feet", "FEET"),
            Map.entry("boots", "FEET"),
            Map.entry("hand", "HAND"),
            Map.entry("main-hand", "HAND"),
            Map.entry("off-hand", "OFF_HAND"));

    public record Choice(String type, String problem) {

        public boolean mannequin() {
            return MANNEQUIN.equals(type);
        }

        public Optional<String> warning() {
            return problem.isEmpty() ? Optional.empty() : Optional.of(problem);
        }
    }

    private NpcBodyType() {
        throw new AssertionError();
    }

    public static String normalize(String type) {
        if (type == null) {
            return "";
        }
        String normalized = type.strip().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return normalized.startsWith(NAMESPACE) ? normalized.substring(NAMESPACE.length()) : normalized;
    }

    public static boolean wellFormed(String type) {
        String normalized = normalize(type);
        return normalized.isEmpty() || TYPE.matcher(normalized).matches();
    }

    public static Choice choose(String wanted, String fallback, Predicate<String> usable) {
        String type = normalize(wanted);
        String problem = "";
        if (!type.isEmpty() && !type.equals(MANNEQUIN)) {
            if (TYPE.matcher(type).matches() && usable.test(type)) {
                return new Choice(type, "");
            }
            problem = "entity '" + wanted + "' is no living entity this server can spawn";
        }
        if (usable.test(MANNEQUIN)) {
            return new Choice(MANNEQUIN, problem.isEmpty() ? "" : problem + ", using a mannequin");
        }
        Choice backup = fallback(fallback, usable);
        if (problem.isEmpty()) {
            return backup;
        }
        problem = problem + ", using " + backup.type();
        return new Choice(backup.type(), backup.problem().isEmpty() ? problem : problem + "; " + backup.problem());
    }

    public static Optional<String> pose(String value) {
        String normalized = normalize(value);
        return normalized.isEmpty() ? Optional.of("STANDING") : Optional.ofNullable(POSES.get(normalized));
    }

    public static Optional<String> slot(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT).replace('_', '-');
        return Optional.ofNullable(SLOTS.get(normalized.equals("offhand") ? "off-hand"
                : normalized.equals("mainhand") ? "main-hand" : normalized));
    }

    private static Choice fallback(String fallback, Predicate<String> usable) {
        String type = normalize(fallback);
        if (!type.isEmpty() && TYPE.matcher(type).matches() && usable.test(type)) {
            return new Choice(type, "");
        }
        return new Choice(ARMOR_STAND, "fallback-entity '" + fallback + "' is no living entity this server can "
                + "spawn, using " + ARMOR_STAND);
    }
}
