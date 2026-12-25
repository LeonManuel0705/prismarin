// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.warp;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.prismarin.api.teleport.NetworkLocation;

public record Warp(String name, String displayName, String description, NetworkLocation location, String icon,
                   String category, String permission, Optional<WarpCost> cost, Optional<WarpRules> rules,
                   Optional<UUID> createdBy, Optional<UUID> updatedBy) {

    public static final int MAX_NAME_LENGTH = 24;
    public static final int MAX_TEXT_LENGTH = 256;
    public static final Set<String> RESERVED = Set.of("edit");

    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0," + (MAX_NAME_LENGTH - 1) + "}");
    private static final Pattern ICON = Pattern.compile("[A-Z0-9_]{0,64}");
    private static final Pattern CATEGORY = Pattern.compile("[a-z0-9_-]{0,32}");
    private static final Pattern PERMISSION = Pattern.compile("[a-z0-9_.*-]{0,128}");

    public Warp {
        name = normalize(name).orElseThrow(() -> new IllegalArgumentException(
                "a warp name is 1 to " + MAX_NAME_LENGTH
                + " of a-z, 0-9, _ and -, starting with a letter or digit"));
        displayName = text(displayName, "display name");
        description = text(description, "description");
        Objects.requireNonNull(location, "location");
        icon = icon == null ? "" : icon.strip().toUpperCase(Locale.ROOT);
        if (!ICON.matcher(icon).matches()) {
            throw new IllegalArgumentException("an icon is a material name such as ENDER_EYE");
        }
        category = category == null ? "" : category.strip().toLowerCase(Locale.ROOT);
        if (!CATEGORY.matcher(category).matches()) {
            throw new IllegalArgumentException("a category is an id of up to 32 of a-z, 0-9, _ and -");
        }
        permission = permission == null ? "" : permission.strip().toLowerCase(Locale.ROOT);
        if (!PERMISSION.matcher(permission).matches()) {
            throw new IllegalArgumentException("a permission is up to 128 of a-z, 0-9, _, -, . and *");
        }
        cost = cost == null ? Optional.empty() : cost;
        rules = rules == null ? Optional.empty() : rules;
        createdBy = createdBy == null ? Optional.empty() : createdBy;
        updatedBy = updatedBy == null ? Optional.empty() : updatedBy;
    }

    public static Warp of(String name, NetworkLocation location, UUID creator) {
        Optional<UUID> by = Optional.ofNullable(creator);
        return new Warp(name, "", "", location, "", "", "", Optional.empty(), Optional.empty(), by, by);
    }

    public static Optional<String> normalize(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String lower = name.strip().toLowerCase(Locale.ROOT);
        return NAME.matcher(lower).matches() ? Optional.of(lower) : Optional.empty();
    }

    public static boolean validName(String name) {
        return normalize(name).isPresent();
    }

    public static boolean reserved(String name) {
        return normalize(name).map(RESERVED::contains).orElse(false);
    }

    public static boolean validPermission(String permission) {
        return permission != null && !permission.isBlank()
                && PERMISSION.matcher(permission.strip().toLowerCase(Locale.ROOT)).matches();
    }

    public static boolean validCategory(String category) {
        return category != null && !category.isBlank()
                && CATEGORY.matcher(category.strip().toLowerCase(Locale.ROOT)).matches();
    }

    public boolean named(String other) {
        return normalize(other).map(name::equals).orElse(false);
    }

    public String shownName() {
        return displayName.isEmpty() ? name : displayName;
    }

    public boolean restricted() {
        return !permission.isEmpty();
    }

    public Warp withName(String name) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withDisplayName(String displayName) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withDescription(String description) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withLocation(NetworkLocation location) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withIcon(String icon) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withCategory(String category) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withPermission(String permission) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                updatedBy);
    }

    public Warp withCost(WarpCost cost) {
        return new Warp(name, displayName, description, location, icon, category, permission, Optional.ofNullable(cost),
                rules, createdBy, updatedBy);
    }

    public Warp withRules(WarpRules rules) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost,
                Optional.ofNullable(rules), createdBy, updatedBy);
    }

    public Warp withCreatedBy(UUID creator) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules,
                Optional.ofNullable(creator), updatedBy);
    }

    public Warp withUpdatedBy(UUID editor) {
        return new Warp(name, displayName, description, location, icon, category, permission, cost, rules, createdBy,
                Optional.ofNullable(editor));
    }

    private static String text(String value, String what) {
        String text = value == null ? "" : value.strip();
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("a warp " + what + " has at most " + MAX_TEXT_LENGTH + " characters");
        }
        return text;
    }
}
