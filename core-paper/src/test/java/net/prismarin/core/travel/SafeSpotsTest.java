package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SafeSpotsTest {

    private record Block(double top, boolean dangerous) {
    }

    private static final Block STONE = new Block(1d, false);
    private static final Block SLAB = new Block(0.5d, false);
    private static final Block FENCE = new Block(1.5d, false);
    private static final Block LAVA = new Block(0d, true);
    private static final Block FIRE = new Block(0d, true);
    private static final Block MAGMA = new Block(1d, true);
    private static final Block WATER = new Block(0d, false);

    private static final class World implements SafeSpots.BlockProbe {

        private final Map<String, Block> blocks = new HashMap<>();

        World set(int x, int y, int z, Block block) {
            blocks.put(x + "," + y + "," + z, block);
            return this;
        }

        World floor(int y, int radius, Block block) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    set(x, y, z, block);
                }
            }
            return this;
        }

        private Block at(int x, int y, int z) {
            return blocks.getOrDefault(x + "," + y + "," + z, new Block(0d, false));
        }

        @Override
        public int minHeight() {
            return -64;
        }

        @Override
        public int maxHeight() {
            return 320;
        }

        @Override
        public double top(int x, int y, int z) {
            return at(x, y, z).top();
        }

        @Override
        public boolean dangerous(int x, int y, int z) {
            return at(x, y, z).dangerous();
        }
    }

    @Test
    void standingOnSolidGroundIsSafe() {
        World world = new World().floor(63, 4, STONE);

        assertTrue(SafeSpots.safe(world, 0.5, 64, 0.5));
        assertEquals(Optional.of(new SafeSpots.Spot(0.3, 64, 0.7)), SafeSpots.find(world, 0.3, 64, 0.7));
    }

    @Test
    void partialBlocksAreAFloorToo() {
        World world = new World().floor(63, 4, STONE).set(0, 64, 0, SLAB).set(1, 64, 0, FENCE);

        assertTrue(SafeSpots.safe(world, 0.5, 64.5, 0.5));
        assertFalse(SafeSpots.safe(world, 0.5, 64.2, 0.5));
        assertTrue(SafeSpots.safe(world, 1.5, 65.5, 0.5));
    }

    @Test
    void solidBlocksAtFeetOrHeadAreUnsafe() {
        World feet = new World().floor(63, 4, STONE).set(0, 64, 0, STONE);
        World head = new World().floor(63, 4, STONE).set(0, 65, 0, STONE);

        assertFalse(SafeSpots.safe(feet, 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(head, 0.5, 64, 0.5));
    }

    @Test
    void dangerousBlocksAreUnsafe() {
        assertFalse(SafeSpots.safe(new World().floor(63, 1, STONE).set(0, 64, 0, FIRE), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(63, 1, STONE).set(0, 65, 0, LAVA), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(63, 1, MAGMA), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(40, 1, STONE).set(0, 50, 0, LAVA), 0.5, 64, 0.5));
    }

    @Test
    void aDropOfMoreThanThreeBlocksIsUnsafeUnlessThePlayerCanFly() {
        assertTrue(SafeSpots.safe(new World().floor(60, 1, STONE), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(59, 1, STONE), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(59, 1, STONE).set(0, 60, 0, SLAB), 0.5, 64, 0.5));
        assertTrue(SafeSpots.safe(new World().floor(59, 1, STONE).set(0, 60, 0, FENCE), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(58, 1, FENCE), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World().floor(40, 1, STONE).set(0, 41, 0, WATER), 0.5, 64, 0.5));
        assertTrue(SafeSpots.safe(new World().floor(40, 1, STONE), 0.5, 64, 0.5, SafeSpots.ANY_DROP));
        assertTrue(SafeSpots.safe(new World().floor(40, 1, STONE), 0.5, 64, 0.5, 30));
        assertFalse(SafeSpots.safe(new World().floor(40, 1, STONE).set(0, 50, 0, LAVA), 0.5, 64, 0.5,
                SafeSpots.ANY_DROP));
    }

    @Test
    void theVoidIsNeverSafe() {
        assertFalse(SafeSpots.safe(new World(), 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(new World(), 0.5, 64, 0.5, SafeSpots.ANY_DROP));
        assertFalse(SafeSpots.safe(new World().floor(63, 1, STONE), 0.5, -70, 0.5));
    }

    @Test
    void aHighDropFindsTheGroundNearbyOrNothing() {
        World pillar = new World().floor(40, 4, STONE).set(2, 61, 0, STONE);

        assertEquals(Optional.of(new SafeSpots.Spot(2.5, 62, 0.5)), SafeSpots.find(pillar, 0.5, 64, 0.5));
        assertEquals(Optional.of(new SafeSpots.Spot(0.5, 64, 0.5)), SafeSpots.find(pillar, 0.5, 64, 0.5,
                SafeSpots.ANY_DROP));
        assertEquals(Optional.empty(), SafeSpots.find(new World().floor(40, 4, STONE), 0.5, 64, 0.5));
    }

    @Test
    void theNearestSafeSpotWithinThreeBlocksIsFound() {
        World world = new World().floor(63, 6, STONE).set(0, 64, 0, LAVA).set(0, 65, 0, LAVA);

        Optional<SafeSpots.Spot> spot = SafeSpots.find(world, 0.5, 64, 0.5);

        assertTrue(spot.isPresent());
        assertEquals(64d, spot.get().y());
        assertEquals(1d, Math.abs(spot.get().x() - 0.5) + Math.abs(spot.get().z() - 0.5));
    }

    @Test
    void aSpotHigherUpCounts() {
        World world = new World().set(0, 63, 0, STONE).set(0, 64, 0, STONE).set(0, 65, 0, STONE)
                .set(2, 65, 0, STONE);

        Optional<SafeSpots.Spot> spot = SafeSpots.find(world, 0.5, 64, 0.5);

        assertEquals(Optional.of(new SafeSpots.Spot(0.5, 66, 0.5)), spot);
    }

    @Test
    void nothingWithinThreeBlocksMeansNoSpot() {
        World world = new World().floor(63, 10, LAVA).set(4, 63, 0, STONE);

        assertEquals(Optional.empty(), SafeSpots.find(world, 0.5, 64, 0.5));
        assertEquals(Optional.empty(), SafeSpots.find(new World(), 0.5, 64, 0.5));
    }

    @Test
    void theWorldSpawnFallbackStandsInTheMiddleOfItsBlock() {
        assertEquals(new SafeSpots.Spot(0.5, 64, 0.5), SafeSpots.centred(0, 64, 0));
        assertEquals(new SafeSpots.Spot(12.5, 70, -3.5), SafeSpots.centred(12.9, 70, -3.2));
        assertEquals(new SafeSpots.Spot(-0.5, 64, 3.5), SafeSpots.centred(-1, 64, 3));
    }

    @Test
    void theWorldSpawnFallbackLooksAroundTheCentre() {
        SafeSpots.Spot centre = SafeSpots.centred(0, 64, 0);
        World walled = new World().floor(63, 6, STONE).set(0, 64, 0, STONE).set(0, 65, 0, STONE);

        Optional<SafeSpots.Spot> spot = SafeSpots.find(walled, centre.x(), centre.y(), centre.z());

        assertTrue(spot.isPresent());
        assertEquals(1d, Math.abs(spot.get().x() - 0.5) + Math.abs(spot.get().z() - 0.5));
        assertEquals(Optional.empty(), SafeSpots.find(new World(), centre.x(), centre.y(), centre.z()));
    }

    @Test
    void theWorldSpawnOnABlockCornerCountsEveryColumnTheBodyTouches() {
        World world = new World().floor(75, 4, STONE).set(-1, 76, -1, STONE).set(-1, 77, -1, STONE);

        assertFalse(SafeSpots.safe(world, 0, 76, 0));
        SafeSpots.Spot centre = SafeSpots.centred(0, 76, 0);
        assertEquals(Optional.of(centre), SafeSpots.find(world, centre.x(), centre.y(), centre.z()));
    }

    @Test
    void aSpotNearABlockEdgeOnlyMovesWhenTheBodyWouldTouchTheNeighbour() {
        World walled = new World().floor(63, 4, STONE).set(-1, 64, 0, STONE).set(-1, 65, 0, STONE);

        assertEquals(Optional.of(new SafeSpots.Spot(0.3, 64, 0.5)), SafeSpots.find(walled, 0.3, 64, 0.5));
        assertFalse(SafeSpots.safe(walled, 0.2, 64, 0.5));
        assertEquals(Optional.of(new SafeSpots.Spot(0.5, 64, 0.5)), SafeSpots.find(walled, 0.2, 64, 0.5));
        assertTrue(SafeSpots.safe(new World().floor(63, 4, STONE), 0.1, 64, 0.1));
    }

    @Test
    void dangerOrAHighBlockBesideTheBodyIsUnsafe() {
        World fire = new World().floor(63, 4, STONE).set(-1, 64, 0, FIRE);
        World fence = new World().floor(63, 4, STONE).set(-1, 63, 0, FENCE);

        assertFalse(SafeSpots.safe(fire, 0.1, 64, 0.5));
        assertTrue(SafeSpots.safe(fire, 0.5, 64, 0.5));
        assertFalse(SafeSpots.safe(fence, 0.1, 64, 0.5));
        assertTrue(SafeSpots.safe(fence, 0.5, 64, 0.5));
        assertTrue(SafeSpots.safe(new World().floor(63, 4, STONE).set(-1, 64, 0, WATER), 0.1, 64, 0.5));
    }

    @Test
    void positionsThatAreNoNumbersAreNeverSafe() {
        assertFalse(SafeSpots.safe(new World().floor(63, 1, STONE), Double.NaN, 64, 0.5));
    }
}
