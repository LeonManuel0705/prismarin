// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.prismarin.api.admin.NoticeText;

public record ParkourCourse(String id, NoticeText name, String world, Optional<ParkourPoint> start,
                            List<ParkourPoint> checkpoints, Optional<ParkourPoint> finish, OptionalDouble fallY,
                            boolean hologram, ParkourRewards rewards) {

    public static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");
    public static final String GAME = "parkour";
    public static final String COMPLETIONS = "completions";
    public static final int MAX_CHECKPOINTS = 100;

    public ParkourCourse {
        if (!validId(id)) {
            throw new IllegalArgumentException("'" + id + "' is no parkour id, use " + ID.pattern());
        }
        id = id.toLowerCase(Locale.ROOT);
        name = name == null ? NoticeText.of(id) : name;
        Objects.requireNonNull(world, "world");
        start = Objects.requireNonNullElse(start, Optional.empty());
        checkpoints = checkpoints == null ? List.of() : List.copyOf(checkpoints);
        finish = Objects.requireNonNullElse(finish, Optional.empty());
        fallY = Objects.requireNonNullElse(fallY, OptionalDouble.empty());
        rewards = Objects.requireNonNullElse(rewards, ParkourRewards.NONE);
    }

    public static ParkourCourse create(String id, String world) {
        return new ParkourCourse(id, null, world, Optional.empty(), List.of(), Optional.empty(),
                OptionalDouble.empty(), true, ParkourRewards.NONE);
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id.toLowerCase(Locale.ROOT)).matches();
    }

    public static String bestTimeKey(String id) {
        return GAME + "." + id.toLowerCase(Locale.ROOT);
    }

    public static String completionsKey(String id) {
        return bestTimeKey(id) + "." + COMPLETIONS;
    }

    public String bestTimeKey() {
        return bestTimeKey(id);
    }

    public String completionsKey() {
        return completionsKey(id);
    }

    public boolean ready() {
        return start.isPresent() && finish.isPresent();
    }

    public boolean named() {
        return !name.equals(NoticeText.of(id));
    }

    public int size() {
        return checkpoints.size();
    }

    public Optional<ParkourPoint> checkpoint(int number) {
        return number < 1 || number > checkpoints.size() ? Optional.empty()
                : Optional.of(checkpoints.get(number - 1));
    }

    public Optional<Role> role(ParkourPoint plate) {
        if (start.filter(plate::samePlate).isPresent()) {
            return Optional.of(new Role(Role.Kind.START, 0));
        }
        if (finish.filter(plate::samePlate).isPresent()) {
            return Optional.of(new Role(Role.Kind.FINISH, 0));
        }
        for (int index = 0; index < checkpoints.size(); index++) {
            if (checkpoints.get(index).samePlate(plate)) {
                return Optional.of(new Role(Role.Kind.CHECKPOINT, index + 1));
            }
        }
        return Optional.empty();
    }

    public List<ParkourPoint> plates() {
        return Stream.of(start.stream(), checkpoints.stream(), finish.stream()).flatMap(points -> points).toList();
    }

    public OptionalDouble lowestPlate() {
        return plates().stream().mapToDouble(ParkourPoint::y).min();
    }

    public ParkourCourse withStart(ParkourPoint point) {
        return new ParkourCourse(id, name, world, Optional.of(point), checkpoints, finish, fallY, hologram,
                rewards);
    }

    public ParkourCourse withFinish(ParkourPoint point) {
        return new ParkourCourse(id, name, world, start, checkpoints, Optional.of(point), fallY, hologram,
                rewards);
    }

    public ParkourCourse withCheckpoint(ParkourPoint point) {
        List<ParkourPoint> updated = new ArrayList<>(checkpoints);
        updated.add(point);
        return new ParkourCourse(id, name, world, start, updated, finish, fallY, hologram, rewards);
    }

    public ParkourCourse withoutCheckpoint(int number) {
        if (number < 1 || number > checkpoints.size()) {
            throw new IllegalArgumentException(id + " has no checkpoint " + number);
        }
        List<ParkourPoint> updated = new ArrayList<>(checkpoints);
        updated.remove(number - 1);
        return new ParkourCourse(id, name, world, start, updated, finish, fallY, hologram, rewards);
    }

    public ParkourCourse withFallY(OptionalDouble value) {
        return new ParkourCourse(id, name, world, start, checkpoints, finish, value, hologram, rewards);
    }

    public record Role(Kind kind, int number) {

        public enum Kind {
            START,
            CHECKPOINT,
            FINISH
        }
    }
}
