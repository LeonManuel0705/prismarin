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
    public boolean dangerous(int x, int y, int z) {
        return DANGEROUS.contains(world.getBlockAt(x, y, z).getType());
    }
}
