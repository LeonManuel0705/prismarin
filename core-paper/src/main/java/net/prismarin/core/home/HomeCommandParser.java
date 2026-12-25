// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import net.prismarin.api.home.Home;
import net.prismarin.core.travel.TravelService;

public final class HomeCommandParser {

    private static final Pattern PLAYER = Pattern.compile("[^\\s:]{1,32}");

    public sealed interface Result permits Self, Other, Usage, BadName, BadPlayer {
    }

    public record Self(Optional<String> name, boolean unsafe) implements Result {
    }

    public record Other(String player, Optional<String> name, boolean unsafe) implements Result {
    }

    public record Usage() implements Result {
    }

    public record BadName(String name) implements Result {
    }

    public record BadPlayer(String player) implements Result {
    }

    private HomeCommandParser() {
        throw new AssertionError();
    }

    public static Result home(String[] args) {
        boolean unsafe = args.length > 0 && args[args.length - 1].equalsIgnoreCase(TravelService.UNSAFE_FLAG);
        String[] rest = unsafe ? Arrays.copyOf(args, args.length - 1) : args;
        return switch (rest.length) {
            case 0 -> new Self(Optional.empty(), unsafe);
            case 1 -> target(rest[0], unsafe);
            default -> new Usage();
        };
    }

    public static Result sethome(String[] args) {
        return switch (args.length) {
            case 0 -> new Self(Optional.of(Home.DEFAULT_NAME), false);
            case 1 -> Home.normalize(args[0]).<Result>map(name -> new Self(Optional.of(name), false))
                    .orElseGet(() -> new BadName(args[0]));
            default -> new Usage();
        };
    }

    public static Result delhome(String[] args) {
        return args.length == 1 ? target(args[0], false) : new Usage();
    }

    public static Result homes(String[] args) {
        return switch (args.length) {
            case 0 -> new Self(Optional.empty(), false);
            case 1 -> PLAYER.matcher(args[0]).matches() ? new Other(args[0], Optional.empty(), false)
                    : new BadPlayer(args[0]);
            default -> new Usage();
        };
    }

    private static Result target(String text, boolean unsafe) {
        int colon = text.indexOf(':');
        if (colon < 0) {
            return Home.normalize(text).<Result>map(name -> new Self(Optional.of(name), unsafe))
                    .orElseGet(() -> new BadName(text));
        }
        String player = text.substring(0, colon);
        String name = text.substring(colon + 1);
        if (!PLAYER.matcher(player).matches()) {
            return new BadPlayer(player);
        }
        return Home.normalize(name).<Result>map(found -> new Other(player, Optional.of(found), unsafe))
                .orElseGet(() -> new BadName(name));
    }
}
