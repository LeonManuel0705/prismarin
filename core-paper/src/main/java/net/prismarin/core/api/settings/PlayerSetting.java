// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api.settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;

public final class PlayerSetting {

    public static final Pattern KEY = ProfileSettingChangedEvent.KEY;
    public static final Pattern OPTION = Pattern.compile("[a-z0-9][a-z0-9._-]{0,31}");
    public static final String ON = "on";
    public static final String OFF = "off";
    public static final List<String> ON_OFF = List.of(ON, OFF);
    public static final SettingLabel DEFAULT_LABEL = SettingLabel.keys("settings.value.");

    private final String key;
    private final String group;
    private final int order;
    private final SettingIcon icon;
    private final Function<Player, List<String>> options;
    private final Function<Player, String> defaultOption;
    private final SettingLabel label;
    private final SettingText name;
    private final List<SettingText> description;
    private final String permission;
    private final String module;
    private final Predicate<Player> condition;
    private final SettingStore store;
    private final String profileKey;

    private PlayerSetting(Builder builder) {
        this.key = builder.key;
        this.group = builder.group;
        this.order = builder.order;
        this.icon = builder.icon;
        this.options = builder.options;
        this.defaultOption = builder.defaultOption;
        this.label = builder.label;
        this.name = builder.name == null ? SettingText.key(textKey(builder.key, "name")) : builder.name;
        this.description = builder.description == null
                ? List.of(SettingText.optionalKey(textKey(builder.key, "lore"))) : builder.description;
        this.permission = builder.permission;
        this.module = builder.module;
        this.condition = builder.condition;
        this.store = builder.store;
        this.profileKey = builder.profileKey == null ? builder.key : builder.profileKey;
    }

    public static Builder builder(String key) {
        return new Builder(key);
    }

    public static String textKey(String key, String part) {
        return "settings.entry." + key + "." + part;
    }

    public String key() {
        return key;
    }

    public String group() {
        return group;
    }

    public int order() {
        return order;
    }

    public SettingIcon icon() {
        return icon;
    }

    public Function<Player, List<String>> options() {
        return options;
    }

    public Function<Player, String> defaultOption() {
        return defaultOption;
    }

    public SettingLabel label() {
        return label;
    }

    public SettingText name() {
        return name;
    }

    public List<SettingText> description() {
        return description;
    }

    public String permission() {
        return permission;
    }

    public String module() {
        return module;
    }

    public Predicate<Player> condition() {
        return condition;
    }

    public Optional<SettingStore> store() {
        return Optional.ofNullable(store);
    }

    public String profileKey() {
        return profileKey;
    }

    @Override
    public String toString() {
        return "PlayerSetting[" + key + "]";
    }

    public static final class Builder {

        private final String key;
        private String group = PlayerSettingsService.GROUP_GAME;
        private int order;
        private SettingIcon icon = SettingIcon.of(Material.COMPARATOR);
        private Function<Player, List<String>> options = player -> ON_OFF;
        private Function<Player, String> defaultOption = player -> null;
        private SettingLabel label = DEFAULT_LABEL;
        private SettingText name;
        private List<SettingText> description;
        private String permission = "";
        private String module = "";
        private Predicate<Player> condition = player -> true;
        private SettingStore store;
        private String profileKey;

        private Builder(String key) {
            this.key = checkKey(key, "setting key");
        }

        public Builder group(String group) {
            if (group == null || !SettingGroup.KEY.matcher(group).matches()) {
                throw new IllegalArgumentException("group key '" + group + "' must match "
                        + SettingGroup.KEY.pattern());
            }
            this.group = group;
            return this;
        }

        public Builder order(int order) {
            this.order = order;
            return this;
        }

        public Builder icon(Material material) {
            this.icon = SettingIcon.of(material);
            return this;
        }

        public Builder icon(SettingIcon icon) {
            this.icon = Objects.requireNonNull(icon, "icon");
            return this;
        }

        public Builder options(String... options) {
            return options(List.of(options));
        }

        public Builder options(List<String> options) {
            List<String> fixed = List.copyOf(options);
            if (fixed.isEmpty()) {
                throw new IllegalArgumentException("a setting needs at least one option");
            }
            fixed.forEach(Builder::checkOption);
            if (fixed.stream().distinct().count() != fixed.size()) {
                throw new IllegalArgumentException("the options " + fixed + " contain one twice");
            }
            this.options = player -> fixed;
            return this;
        }

        public Builder options(Function<Player, List<String>> options) {
            this.options = Objects.requireNonNull(options, "options");
            return this;
        }

        public Builder defaultOption(String option) {
            String fixed = checkOption(option);
            this.defaultOption = player -> fixed;
            return this;
        }

        public Builder defaultOption(Function<Player, String> option) {
            this.defaultOption = Objects.requireNonNull(option, "option");
            return this;
        }

        public Builder label(SettingLabel label) {
            this.label = Objects.requireNonNull(label, "label");
            return this;
        }

        public Builder name(String messageKey) {
            return name(SettingText.key(messageKey));
        }

        public Builder name(SettingText name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        public Builder description(String... messageKeys) {
            this.description = Arrays.stream(messageKeys).map(SettingText::key).toList();
            return this;
        }

        public Builder description(SettingText first, SettingText... more) {
            List<SettingText> lines = new ArrayList<>();
            lines.add(Objects.requireNonNull(first, "first"));
            lines.addAll(List.of(more));
            this.description = List.copyOf(lines);
            return this;
        }

        public Builder permission(String permission) {
            this.permission = permission == null ? "" : permission.strip();
            return this;
        }

        public Builder module(String module) {
            this.module = module == null ? "" : module.strip();
            return this;
        }

        public Builder visibleWhen(Predicate<Player> condition) {
            this.condition = Objects.requireNonNull(condition, "condition");
            return this;
        }

        public Builder store(SettingStore store) {
            this.store = Objects.requireNonNull(store, "store");
            return this;
        }

        public Builder profileKey(String profileKey) {
            this.profileKey = checkKey(profileKey, "profile key");
            return this;
        }

        public PlayerSetting build() {
            return new PlayerSetting(this);
        }

        private static String checkKey(String key, String kind) {
            if (key == null || !KEY.matcher(key).matches()) {
                throw new IllegalArgumentException(kind + " '" + key + "' must match " + KEY.pattern());
            }
            return key;
        }

        private static String checkOption(String option) {
            if (option == null || !OPTION.matcher(option).matches()) {
                throw new IllegalArgumentException("option '" + option + "' must match " + OPTION.pattern());
            }
            return option;
        }
    }
}
