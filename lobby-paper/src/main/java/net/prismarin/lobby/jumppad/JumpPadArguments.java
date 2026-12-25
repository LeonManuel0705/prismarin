// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

public final class JumpPadArguments {

    public static final List<String> ACTIONS = List.of("create", "remove", "list", "reload");

    public sealed interface Result permits Create, Remove, Listing, Reload, Invalid {
    }

    public record Create(String id, OptionalDouble power, OptionalDouble height) implements Result {
    }

    public record Remove(String id) implements Result {
    }

    public record Listing() implements Result {
    }

    public record Reload() implements Result {
    }

    public record Invalid(String messageKey, String value) implements Result {
    }

    private JumpPadArguments() {
        throw new AssertionError();
    }

    public static Result parse(String[] args) {
        if (args.length == 0) {
            return usage();
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        return switch (action) {
            case "create" -> create(args);
            case "remove" -> args.length == 2 ? id(args[1], new Remove(args[1].toLowerCase(Locale.ROOT))) : usage();
            case "list" -> args.length == 1 ? new Listing() : usage();
            case "reload" -> args.length == 1 ? new Reload() : usage();
            default -> usage();
        };
    }

    private static Result create(String[] args) {
        if (args.length < 2 || args.length > 4) {
            return usage();
        }
        if (!JumpPad.validId(args[1])) {
            return new Invalid("lobby.jump-pad.invalid-id", args[1]);
        }
        OptionalDouble power = OptionalDouble.empty();
        OptionalDouble height = OptionalDouble.empty();
        if (args.length >= 3) {
            power = speed(args[2]);
            if (power.isEmpty()) {
                return new Invalid("lobby.jump-pad.invalid-power", args[2]);
            }
        }
        if (args.length == 4) {
            height = speed(args[3]);
            if (height.isEmpty()) {
                return new Invalid("lobby.jump-pad.invalid-height", args[3]);
            }
        }
        return new Create(args[1].toLowerCase(Locale.ROOT), power, height);
    }

    private static Result id(String raw, Result valid) {
        return JumpPad.validId(raw) ? valid : new Invalid("lobby.jump-pad.invalid-id", raw);
    }

    private static OptionalDouble speed(String raw) {
        try {
            double value = Double.parseDouble(raw.strip().replace(',', '.'));
            if (!Double.isFinite(value) || value < 0.0 || value > JumpPadMath.MAX_SPEED) {
                return OptionalDouble.empty();
            }
            return OptionalDouble.of(value);
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    private static Invalid usage() {
        return new Invalid("lobby.jump-pad.usage", "");
    }
}
