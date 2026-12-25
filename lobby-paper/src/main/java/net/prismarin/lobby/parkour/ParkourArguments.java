// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;

public final class ParkourArguments {

    public static final String OFF = "off";
    public static final double MIN_HEIGHT = -2048.0;
    public static final double MAX_HEIGHT = 4096.0;

    public enum Kind {
        CREATE("create", true, Shape.COURSE),
        SET_START("setstart", true, Shape.COURSE),
        ADD_CHECKPOINT("addcheckpoint", true, Shape.COURSE),
        REMOVE_CHECKPOINT("removecheckpoint", true, Shape.NUMBER),
        SET_FINISH("setfinish", true, Shape.COURSE),
        SET_FALL("setfall", true, Shape.HEIGHT),
        REMOVE("remove", true, Shape.COURSE),
        LIST("list", true, Shape.NONE),
        INFO("info", true, Shape.COURSE),
        RELOAD("reload", true, Shape.NONE),
        LEAVE("leave", false, Shape.NONE),
        CHECKPOINT("checkpoint", false, Shape.NONE),
        RESTART("restart", false, Shape.NONE),
        TOP("top", false, Shape.COURSE);

        private final String id;
        private final boolean admin;
        private final Shape shape;

        Kind(String id, boolean admin, Shape shape) {
            this.id = id;
            this.admin = admin;
            this.shape = shape;
        }

        public String id() {
            return id;
        }

        public boolean admin() {
            return admin;
        }

        public boolean takesCourse() {
            return shape != Shape.NONE;
        }

        public static Optional<Kind> byId(String id) {
            String normalized = id.strip().toLowerCase(Locale.ROOT);
            return Arrays.stream(values()).filter(kind -> kind.id.equals(normalized)).findFirst();
        }

        public static List<Kind> forPlayers() {
            return Arrays.stream(values()).filter(kind -> !kind.admin).toList();
        }
    }

    private enum Shape {
        NONE,
        COURSE,
        NUMBER,
        HEIGHT
    }

    public sealed interface Result permits Action, Invalid {
    }

    public record Action(Kind kind, String course, int number, OptionalDouble height) implements Result {

        public Action {
            course = course == null ? "" : course;
            height = height == null ? OptionalDouble.empty() : height;
        }
    }

    public record Invalid(String messageKey, String value, boolean admin) implements Result {
    }

    private ParkourArguments() {
        throw new AssertionError();
    }

    public static Result parse(String[] args) {
        if (args.length == 0) {
            return new Invalid("lobby.parkour.usage", "", false);
        }
        Optional<Kind> found = Kind.byId(args[0]);
        if (found.isEmpty()) {
            return new Invalid("lobby.parkour.usage", args[0], false);
        }
        Kind kind = found.get();
        int expected = switch (kind.shape) {
            case NONE -> 1;
            case COURSE -> 2;
            case NUMBER, HEIGHT -> 3;
        };
        if (args.length != expected) {
            return new Invalid(kind.admin ? "lobby.parkour.usage-admin" : "lobby.parkour.usage", "", kind.admin);
        }
        if (kind.shape == Shape.NONE) {
            return new Action(kind, "", 0, OptionalDouble.empty());
        }
        if (!ParkourCourse.validId(args[1])) {
            return new Invalid("lobby.parkour.invalid-id", args[1], kind.admin);
        }
        String course = args[1].toLowerCase(Locale.ROOT);
        return switch (kind.shape) {
            case NUMBER -> number(kind, course, args[2]);
            case HEIGHT -> height(kind, course, args[2]);
            default -> new Action(kind, course, 0, OptionalDouble.empty());
        };
    }

    private static Result number(Kind kind, String course, String value) {
        if (!value.matches("\\d{1,3}") || Integer.parseInt(value) < 1) {
            return new Invalid("lobby.parkour.invalid-number", value, kind.admin);
        }
        return new Action(kind, course, Integer.parseInt(value), OptionalDouble.empty());
    }

    private static Result height(Kind kind, String course, String value) {
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        if (normalized.equals(OFF)) {
            return new Action(kind, course, 0, OptionalDouble.empty());
        }
        try {
            double parsed = Double.parseDouble(normalized.replace(',', '.'));
            if (!Double.isFinite(parsed) || parsed < MIN_HEIGHT || parsed > MAX_HEIGHT) {
                return new Invalid("lobby.parkour.invalid-height", value, kind.admin);
            }
            return new Action(kind, course, 0, OptionalDouble.of(parsed));
        } catch (NumberFormatException e) {
            return new Invalid("lobby.parkour.invalid-height", value, kind.admin);
        }
    }
}
