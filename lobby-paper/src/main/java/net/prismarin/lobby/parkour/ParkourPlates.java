// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.prismarin.lobby.util.BlockKeys;

public final class ParkourPlates {

    public static final ParkourPlates EMPTY = new ParkourPlates(Map.of());

    public record Plate(String course, ParkourCourse.Role role) {
    }

    private final Map<String, Map<Long, List<Plate>>> byWorld;

    private ParkourPlates(Map<String, Map<Long, List<Plate>>> byWorld) {
        this.byWorld = byWorld;
    }

    public static ParkourPlates of(Collection<ParkourCourse> courses) {
        Map<String, Map<Long, List<Plate>>> byWorld = new HashMap<>();
        for (ParkourCourse course : courses) {
            if (!course.ready()) {
                continue;
            }
            Map<Long, List<Plate>> plates = byWorld.computeIfAbsent(course.world(), world -> new HashMap<>());
            for (ParkourPoint point : course.plates()) {
                course.role(point).ifPresent(role -> plates
                        .computeIfAbsent(BlockKeys.pack(point.x(), point.y(), point.z()), key -> new ArrayList<>())
                        .add(new Plate(course.id(), role)));
            }
        }
        Map<String, Map<Long, List<Plate>>> frozen = new HashMap<>();
        byWorld.forEach((world, plates) -> {
            Map<Long, List<Plate>> copy = new HashMap<>();
            plates.forEach((key, list) -> copy.put(key, List.copyOf(list)));
            frozen.put(world, Map.copyOf(copy));
        });
        return new ParkourPlates(Map.copyOf(frozen));
    }

    public List<Plate> at(String world, int x, int y, int z) {
        Map<Long, List<Plate>> plates = byWorld.get(world);
        if (plates == null) {
            return List.of();
        }
        return plates.getOrDefault(BlockKeys.pack(x, y, z), List.of());
    }

    public boolean isEmpty() {
        return byWorld.isEmpty();
    }
}
