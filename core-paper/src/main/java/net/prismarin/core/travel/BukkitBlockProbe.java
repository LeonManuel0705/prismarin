// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

public final class BukkitBlockProbe implements SafeSpots.BlockProbe {

    private static final Set<Material> DANGEROUS = Set.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.MAGMA_BLOCK, Material.CACTUS, Material.POWDER_SNOW, Material.CAMPFIRE, Material.SOUL_CAMPFIRE);

    private final World world;

    public BukkitBlockProbe(World world) {
        this.world = world;
    }

    @Override
    public int minHeight() {
        return world.getMinHeight();
    }

    @Override
    public int maxHeight() {
        return world.getMaxHeight();
    }

    @Override
    public double top(int x, int y, int z) {
        Block block = world.getBlockAt(x, y, z);
        if (block.isPassable()) {
            return 0d;
        }
        double top = 0d;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            top = Math.max(top, box.getMaxY());
        }
        return top;
    }

    @Override
    public boolean blocks(int x, int y, int z, SafeSpots.Body body) {
        Block block = world.getBlockAt(x, y, z);
        if (block.isPassable()) {
            return false;
        }
        BoundingBox relative = new BoundingBox(body.minX() - x, body.minY() - y, body.minZ() - z,
                body.maxX() - x, body.maxY() - y, body.maxZ() - z);
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            if (box.overlaps(relative)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public double topUnder(int x, int y, int z, SafeSpots.Body body) {
        Block block = world.getBlockAt(x, y, z);
        if (block.isPassable()) {
            return 0d;
        }
        double top = 0d;
        for (BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            if (box.getMinX() < body.maxX() - x && box.getMaxX() > body.minX() - x
                    && box.getMinZ() < body.maxZ() - z && box.getMaxZ() > body.minZ() - z) {
                top = Math.max(top, box.getMaxY());
            }
        }
        return top;
    }

    @Override
    public boolean dangerous(int x, int y, int z) {
        return DANGEROUS.contains(world.getBlockAt(x, y, z).getType());
    }
}
