// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.prismarin.lobby.api.LobbyNpc;

public final class NpcArguments {

    public static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    public static final List<String> ACTIONS = List.of("create", "remove", "move", "list", "skin", "name", "reload");

    static final String USAGE = "lobby.npc.usage";

    public sealed interface Result permits Create, Remove, Move, Skin, Name, Listing, Reload, Invalid {
    }

    public record Create(String id, String group) implements Result {
    }

    public record Remove(String id) implements Result {
    }

    public record Move(String id) implements Result {
    }

    public record Skin(String id, String player) implements Result {
    }

    public record Name(String id, String text) implements Result {
    }

    public record Listing() implements Result {
    }

    public record Reload() implements Result {
    }

    public record Invalid(String messageKey, String value) implements Result {
    }

    private NpcArguments() {
        throw new AssertionError();
    }

    public static Result parse(String[] args) {
        if (args.length == 0) {
            return usage();
        }
        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> new Listing();
            case "reload" -> new Reload();
            case "create" -> args.length == 2 || args.length == 3
                    ? withId(args[1], id -> new Create(id, group(args)))
                    : usage();
            case "remove" -> args.length == 2 ? withId(args[1], Remove::new) : usage();
            case "move" -> args.length == 2 ? withId(args[1], Move::new) : usage();
            case "skin" -> args.length == 3 ? withId(args[1], id -> skin(id, args[2])) : usage();
            case "name" -> args.length >= 2 ? withId(args[1], id -> new Name(id, text(args))) : usage();
            default -> usage();
        };
    }

    private static Result withId(String value, Function<String, Result> next) {
        if (!LobbyNpc.validId(value)) {
            return new Invalid("lobby.npc.invalid-id", value);
        }
        return next.apply(value.toLowerCase(Locale.ROOT));
    }

    private static Result skin(String id, String player) {
        if (!PLAYER_NAME.matcher(player).matches()) {
            return new Invalid("lobby.npc.invalid-player", player);
        }
        return new Skin(id, player);
    }

    private static String group(String[] args) {
        return args.length == 3 ? args[2].strip().toLowerCase(Locale.ROOT) : "";
    }

    private static String text(String[] args) {
        return String.join(" ", Arrays.copyOfRange(args, 2, args.length)).strip();
    }

    private static Invalid usage() {
        return new Invalid(USAGE, "");
    }
}
