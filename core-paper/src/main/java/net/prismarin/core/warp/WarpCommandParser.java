// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelService;

public final class WarpCommandParser {

    public static final String EDIT = "edit";
    public static final String HAND = "hand";
    public static final String NONE = "none";
    public static final String CLEAR = "-";
    public static final String DEFAULT = "default";
    public static final List<String> FIELDS = List.of("icon", "category", "permission", "cost", "rules", "name",
            "description", "rename");
    public static final List<String> RULE_ACTIONS = List.of("mode", "add", "remove", "clear", "default");

    private static final Pattern MATERIAL = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final Pattern CURRENCY = Pattern.compile("[a-z0-9_-]{1,32}");

    public enum Bad {
        ICON,
        CATEGORY,
        PERMISSION,
        AMOUNT,
        CURRENCY,
        MODE,
        PLACE,
        LENGTH
    }

    public sealed interface Result permits Teleport, Menu, AdminMenu, EditMenu, Edit, Rename, Create, Delete, Usage,
            BadName, Reserved, BadValue {
    }

    public record Teleport(String name, boolean unsafe) implements Result {
    }

    public record Menu() implements Result {
    }

    public record AdminMenu() implements Result {
    }

    public record EditMenu(String name) implements Result {
    }

    public record Edit(String name, Change change) implements Result {
    }

    public record Rename(String name, String to) implements Result {
    }

    public record Create(String name) implements Result {
    }

    public record Delete(String name, boolean confirmed) implements Result {
    }

    public record Usage(String key) implements Result {
    }

    public record BadName(String name) implements Result {
    }

    public record Reserved(String name) implements Result {
    }

    public record BadValue(Bad kind, String value) implements Result {
    }

    public sealed interface Change permits Icon, Category, Permission, Cost, CostDefault, RulesMode, RulesAdd,
            RulesRemove, RulesClear, RulesDefault, DisplayName, Description {
    }

    public record Icon(Optional<String> material) implements Change {
    }

    public record Category(Optional<String> id) implements Change {
    }

    public record Permission(Optional<String> node) implements Change {
    }

    public record Cost(long amount, Optional<String> currency) implements Change {
    }

    public record CostDefault() implements Change {
    }

    public record RulesMode(WarpRules.Mode mode) implements Change {
    }

    public record RulesAdd(String place) implements Change {
    }

    public record RulesRemove(String place) implements Change {
    }

    public record RulesClear() implements Change {
    }

    public record RulesDefault() implements Change {
    }

    public record DisplayName(String text) implements Change {
    }

    public record Description(String text) implements Change {
    }

    private WarpCommandParser() {
        throw new AssertionError();
    }

    public static Result warp(String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase(EDIT)) {
            return edit(Arrays.copyOfRange(args, 1, args.length));
        }
        boolean unsafe = args.length > 0 && args[args.length - 1].equalsIgnoreCase(TravelService.UNSAFE_FLAG);
        String[] rest = unsafe ? Arrays.copyOf(args, args.length - 1) : args;
        return switch (rest.length) {
            case 0 -> new Menu();
            case 1 -> Warp.normalize(rest[0]).<Result>map(name -> new Teleport(name, unsafe))
                    .orElseGet(() -> new BadName(rest[0]));
            default -> new Usage("warp");
        };
    }

    public static Result warps(String[] args) {
        return args.length == 0 ? new Menu() : new Usage("warps");
    }

    public static Result setwarp(String[] args) {
        if (args.length != 1) {
            return new Usage("setwarp");
        }
        Optional<String> name = Warp.normalize(args[0]);
        if (name.isEmpty()) {
            return new BadName(args[0]);
        }
        return Warp.reserved(name.get()) ? new Reserved(name.get()) : new Create(name.get());
    }

    public static Result delwarp(String[] args) {
        boolean confirmed = args.length == 2 && args[1].equalsIgnoreCase(DeleteConfirmations.FLAG);
        if (args.length != 1 && !confirmed) {
            return new Usage("delwarp");
        }
        return Warp.normalize(args[0]).<Result>map(name -> new Delete(name, confirmed))
                .orElseGet(() -> new BadName(args[0]));
    }

    public static Result edit(String[] args) {
        if (args.length == 0) {
            return new AdminMenu();
        }
        Optional<String> name = Warp.normalize(args[0]);
        if (name.isEmpty()) {
            return new BadName(args[0]);
        }
        if (args.length == 1) {
            return new EditMenu(name.get());
        }
        return change(name.get(), args[1], Arrays.copyOfRange(args, 2, args.length));
    }

    public static Result change(String name, String field, String[] values) {
        String key = field.toLowerCase(Locale.ROOT);
        return switch (key) {
            case "icon" -> icon(name, values);
            case "category" -> category(name, values);
            case "permission" -> permission(name, values);
            case "cost" -> cost(name, values);
            case "rules" -> rules(name, values);
            case "name", "description" -> text(name, key, values);
            case "rename" -> rename(name, values);
            default -> new Usage("edit");
        };
    }

    private static Result rename(String name, String[] values) {
        if (values.length != 1) {
            return new Usage("rename");
        }
        Optional<String> to = Warp.normalize(values[0]);
        if (to.isEmpty()) {
            return new BadName(values[0]);
        }
        return Warp.reserved(to.get()) ? new Reserved(to.get()) : new Rename(name, to.get());
    }

    private static Result icon(String name, String[] values) {
        if (values.length == 0) {
            return new Edit(name, new Icon(Optional.empty()));
        }
        if (values.length > 1) {
            return new Usage("icon");
        }
        if (values[0].equalsIgnoreCase(HAND)) {
            return new Edit(name, new Icon(Optional.empty()));
        }
        String material = values[0].strip().toUpperCase(Locale.ROOT);
        if (material.startsWith("MINECRAFT:")) {
            material = material.substring("MINECRAFT:".length());
        }
        return MATERIAL.matcher(material).matches() ? new Edit(name, new Icon(Optional.of(material)))
                : new BadValue(Bad.ICON, values[0]);
    }

    private static Result category(String name, String[] values) {
        if (values.length != 1) {
            return new Usage("category");
        }
        if (clears(values[0])) {
            return new Edit(name, new Category(Optional.empty()));
        }
        return Warp.validCategory(values[0])
                ? new Edit(name, new Category(Optional.of(values[0].strip().toLowerCase(Locale.ROOT))))
                : new BadValue(Bad.CATEGORY, values[0]);
    }

    private static Result permission(String name, String[] values) {
        if (values.length != 1) {
            return new Usage("permission");
        }
        if (clears(values[0])) {
            return new Edit(name, new Permission(Optional.empty()));
        }
        return Warp.validPermission(values[0])
                ? new Edit(name, new Permission(Optional.of(values[0].strip().toLowerCase(Locale.ROOT))))
                : new BadValue(Bad.PERMISSION, values[0]);
    }

    private static Result cost(String name, String[] values) {
        if (values.length == 1 && values[0].equalsIgnoreCase(DEFAULT)) {
            return new Edit(name, new CostDefault());
        }
        if (values.length < 1 || values.length > 2) {
            return new Usage("cost");
        }
        Optional<Long> amount = amount(values[0]);
        if (amount.isEmpty()) {
            return new BadValue(Bad.AMOUNT, values[0]);
        }
        if (values.length == 1) {
            return new Edit(name, new Cost(amount.get(), Optional.empty()));
        }
        String currency = values[1].strip().toLowerCase(Locale.ROOT);
        return CURRENCY.matcher(currency).matches()
                ? new Edit(name, new Cost(amount.get(), Optional.of(currency)))
                : new BadValue(Bad.CURRENCY, values[1]);
    }

    private static Result rules(String name, String[] values) {
        if (values.length == 1) {
            return switch (values[0].toLowerCase(Locale.ROOT)) {
                case "clear" -> new Edit(name, new RulesClear());
                case DEFAULT -> new Edit(name, new RulesDefault());
                default -> new Usage("rules");
            };
        }
        if (values.length != 2) {
            return new Usage("rules");
        }
        String value = values[1];
        return switch (values[0].toLowerCase(Locale.ROOT)) {
            case "mode" -> WarpRules.Mode.byId(value).<Result>map(mode -> new Edit(name, new RulesMode(mode)))
                    .orElseGet(() -> new BadValue(Bad.MODE, value));
            case "add" -> place(value).<Result>map(place -> new Edit(name, new RulesAdd(place)))
                    .orElseGet(() -> new BadValue(Bad.PLACE, value));
            case "remove" -> WarpRules.normalize(value).<Result>map(place -> new Edit(name, new RulesRemove(place)))
                    .orElseGet(() -> new BadValue(Bad.PLACE, value));
            default -> new Usage("rules");
        };
    }

    private static Result text(String name, String field, String[] values) {
        if (values.length == 0) {
            return new Usage(field);
        }
        String text = String.join(" ", values).strip();
        if (clears(text)) {
            text = "";
        }
        if (text.length() > Warp.MAX_TEXT_LENGTH) {
            return new BadValue(Bad.LENGTH, String.valueOf(text.length()));
        }
        return new Edit(name, field.equals("name") ? new DisplayName(text) : new Description(text));
    }

    public static Optional<String> place(String text) {
        if (text == null || !(PlaceRules.parse(text) instanceof PlaceRules.Valid)) {
            return Optional.empty();
        }
        return WarpRules.normalize(text);
    }

    static Optional<Long> amount(String text) {
        try {
            long amount = Long.parseLong(text.strip());
            return amount < 0L || amount > WarpCost.MAX_AMOUNT ? Optional.empty() : Optional.of(amount);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    static boolean clears(String text) {
        String value = text == null ? "" : text.strip();
        return value.equalsIgnoreCase(NONE) || value.equals(CLEAR);
    }
}
