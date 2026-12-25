// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.prismarin.lobby.util.BlockKeys;

public final class JumpPadIndex {

    public static final JumpPadIndex EMPTY = new JumpPadIndex(Map.of(), Map.of());

    private final Map<String, Map<Long, JumpPad>> pads;
    private final Map<String, JumpPadCombination> combinations;

    private JumpPadIndex(Map<String, Map<Long, JumpPad>> pads, Map<String, JumpPadCombination> combinations) {
        this.pads = pads;
        this.combinations = combinations;
    }

    public static JumpPadIndex of(Collection<JumpPad> pads, Collection<JumpPadCombination> combinations) {
        Map<String, Map<Long, JumpPad>> byWorld = new HashMap<>();
        for (JumpPad pad : pads) {
            byWorld.computeIfAbsent(pad.world(), world -> new HashMap<>())
                    .putIfAbsent(BlockKeys.pack(pad.x(), pad.y(), pad.z()), pad);
        }
        Map<String, Map<Long, JumpPad>> frozen = new HashMap<>();
        byWorld.forEach((world, placed) -> frozen.put(world, Map.copyOf(placed)));
        Map<String, JumpPadCombination> byBlocks = new HashMap<>();
        for (JumpPadCombination combination : combinations) {
            if (combination.enabled()) {
                byBlocks.putIfAbsent(key(combination.plate(), combination.block()), combination);
            }
        }
        return new JumpPadIndex(Map.copyOf(frozen), Map.copyOf(byBlocks));
    }

    public Optional<JumpPad> at(String world, int x, int y, int z) {
        Map<Long, JumpPad> placed = pads.get(world);
        return placed == null ? Optional.empty() : Optional.ofNullable(placed.get(BlockKeys.pack(x, y, z)));
    }

    public Optional<JumpPadCombination> combination(String plate, String block) {
        return combinations.isEmpty() ? Optional.empty() : Optional.ofNullable(combinations.get(key(plate, block)));
    }

    public boolean isEmpty() {
        return pads.isEmpty() && combinations.isEmpty();
    }

    private static String key(String plate, String block) {
        return plate + "|" + block;
    }
}
