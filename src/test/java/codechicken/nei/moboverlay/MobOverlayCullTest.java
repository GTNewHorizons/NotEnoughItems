package codechicken.nei.moboverlay;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * {@link MobOverlayCull#showsCell} is true only for a cell inside the distance in which Angelica renders terrain.
 */
class MobOverlayCullTest {

    private static final long SEED = 512;
    private static final int RANDOM_CASES = 400;

    /**
     * Angelica renders each block within the cull distance of the view entity, so the depth test discards a mark inside
     * the cull behind terrain.
     */
    @Test
    void acceptedCellIsInsideCullDistanceOfMovedViewEntity() {
        final Random random = new Random(SEED);
        int checkedCells = 0;
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            for (int move = 0; move < 20; move++) {
                // a move of up to 1.5 blocks along each axis is under the margin about a quarter of the time
                final double MOVE_SPAN = 3;
                final double viewEntityX = cullCase.viewEntityX + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityY = cullCase.viewEntityY + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityZ = cullCase.viewEntityZ + (random.nextDouble() - 0.5) * MOVE_SPAN;
                if (cull.reachesPastTerrain(viewEntityX, viewEntityY, viewEntityZ, cullCase.cullDistance)) continue;

                for (int cell = 0; cell < 50; cell++) {
                    final int x = (int) Math
                            .floor(cull.centreX() + (random.nextDouble() - 0.5) * 2 * (cull.radius() + 2));
                    final int y = (int) Math
                            .floor(cull.centreY() + (random.nextDouble() - 0.5) * 2 * (cull.radius() + 2));
                    final int z = (int) Math
                            .floor(cull.centreZ() + (random.nextDouble() - 0.5) * 2 * (cull.radius() + 2));
                    if (!cull.showsCell(x, y, z)) continue;

                    checkedCells++;
                    assertCellInsideCullDistance(x, y, z, viewEntityX, viewEntityY, viewEntityZ, cullCase.cullDistance);
                }
            }
        }
        assertTrue(checkedCells > 1000, "too few accepted cells: " + checkedCells);
    }

    @Test
    void moveUnderOneBlockKeepsCullWithinTerrain() {
        final Random random = new Random(SEED);
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            for (int move = 0; move < 20; move++) {
                final double MAX_MOVE = 1 - 1e-9;
                final double angle = random.nextDouble() * 2 * Math.PI;
                final double horizontalMove = random.nextDouble() * MAX_MOVE;
                final double viewEntityX = cullCase.viewEntityX + Math.cos(angle) * horizontalMove;
                final double viewEntityY = cullCase.viewEntityY + (random.nextDouble() * 2 - 1) * MAX_MOVE;
                final double viewEntityZ = cullCase.viewEntityZ + Math.sin(angle) * horizontalMove;
                assertFalse(
                        cull.reachesPastTerrain(viewEntityX, viewEntityY, viewEntityZ, cullCase.cullDistance),
                        cullCase.toString());
            }
        }
    }

    @Test
    void chunkCoverAgreesWithEachCell() {
        final Random random = new Random(SEED);
        final int[] coverCounts = new int[MobOverlayCull.ChunkCover.values().length];
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            for (int chunk = 0; chunk < 4; chunk++) {
                final int chunkSpread = (int) Math.ceil(cull.radius() / 16) + 2;
                final int chunkX = ((int) Math.floor(cull.centreX()) >> 4) + random.nextInt(2 * chunkSpread)
                        - chunkSpread;
                final int chunkZ = ((int) Math.floor(cull.centreZ()) >> 4) + random.nextInt(2 * chunkSpread)
                        - chunkSpread;
                final int minY = (int) Math.floor(cull.centreY()) - random.nextInt((int) cull.radius() + 4);
                final int maxY = minY + 1 + random.nextInt(24);
                final MobOverlayCull.ChunkCover cover = cull.classifyChunk(chunkX, chunkZ, minY, maxY);
                coverCounts[cover.ordinal()]++;
                assertCoverMatchesCells(cull, cover, chunkX, chunkZ, minY, maxY);
            }
        }
        for (MobOverlayCull.ChunkCover cover : MobOverlayCull.ChunkCover.values()) {
            assertTrue(coverCounts[cover.ordinal()] > 0, "no chunk is " + cover);
        }
    }

    @Test
    void newCullFallsShortOfOnlyLongerDistance() {
        final Random random = new Random(SEED);
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            assertFalse(cull.fallsShortOfTerrain(cullCase.cullDistance), cullCase.toString());
            assertTrue(cull.fallsShortOfTerrain(cullCase.cullDistance * 2 + 8), cullCase.toString());
        }
    }

    @Test
    void cellReachingRadiusIsOutside() {
        final double EPSILON = 1e-9;
        // the cell from (0, 0, 0) to (1, 1, 1) reaches 1 block above the centre
        assertFalse(new MobOverlayCull(0.5, 0, 0.5, 1).showsCell(0, 0, 0));
        assertTrue(new MobOverlayCull(0.5, 0, 0.5, 1 + EPSILON).showsCell(0, 0, 0));
        // the cell from (2, 0, 3) to (3, 1, 4) reaches 5 blocks from the centre, horizontally
        assertFalse(new MobOverlayCull(0, 0.5, 0, 5).showsCell(2, 0, 3));
        assertTrue(new MobOverlayCull(0, 0.5, 0, 5 + EPSILON).showsCell(2, 0, 3));
    }

    private static void assertCellInsideCullDistance(int x, int y, int z, double viewEntityX, double viewEntityY,
            double viewEntityZ, double cullDistance) {
        for (int cornerX = x; cornerX <= x + 1; cornerX++) {
            for (int cornerY = y; cornerY <= y + 1; cornerY++) {
                for (int cornerZ = z; cornerZ <= z + 1; cornerZ++) {
                    final double horizontalDistance = Math.hypot(cornerX - viewEntityX, cornerZ - viewEntityZ);
                    final String corner = cornerX + " " + cornerY + " " + cornerZ;
                    assertTrue(horizontalDistance < cullDistance, corner);
                    assertTrue(Math.abs(cornerY - viewEntityY) < cullDistance, corner);
                }
            }
        }
    }

    private static void assertCoverMatchesCells(MobOverlayCull cull, MobOverlayCull.ChunkCover cover, int chunkX,
            int chunkZ, int minY, int maxY) {
        boolean hasInsideCell = false;
        boolean hasOutsideCell = false;
        for (int x = chunkX << 4; x < (chunkX + 1) << 4; x++) {
            for (int z = chunkZ << 4; z < (chunkZ + 1) << 4; z++) {
                for (int y = minY; y < maxY; y++) {
                    if (cull.showsCell(x, y, z)) {
                        hasInsideCell = true;
                    } else {
                        hasOutsideCell = true;
                    }
                }
            }
        }
        switch (cover) {
            case INSIDE -> assertFalse(hasOutsideCell, cull.toString());
            case OUTSIDE -> assertFalse(hasInsideCell, cull.toString());
            case CROSSING -> {}
        }
    }

    private static List<CullCase> generateCases(Random random) {
        final List<CullCase> cases = new ArrayList<>();
        // boundary values: cull distances at most the margin, Blindness, and centres on block corners
        for (double cullDistance : new double[] { 0.5, 1, 1.5, 2, 4, 5.5, 16, 32, 192.5, 1024 }) {
            cases.add(new CullCase(0, 0, 0, cullDistance));
            cases.add(new CullCase(0.5, 64.5, 0.5, cullDistance));
            cases.add(new CullCase(-0.999, 12.25, -16, cullDistance));
        }
        for (int i = 0; i < RANDOM_CASES; i++) {
            cases.add(
                    new CullCase(
                            (random.nextDouble() - 0.5) * 2000,
                            random.nextDouble() * 256,
                            (random.nextDouble() - 0.5) * 2000,
                            1.5 + random.nextDouble() * 200));
        }
        return cases;
    }

    private static final class CullCase {

        private final double viewEntityX;
        private final double viewEntityY;
        private final double viewEntityZ;
        private final double cullDistance;

        private CullCase(double viewEntityX, double viewEntityY, double viewEntityZ, double cullDistance) {
            this.viewEntityX = viewEntityX;
            this.viewEntityY = viewEntityY;
            this.viewEntityZ = viewEntityZ;
            this.cullDistance = cullDistance;
        }

        private MobOverlayCull createCull() {
            return MobOverlayCull.createAround(viewEntityX, viewEntityY, viewEntityZ, cullDistance);
        }

        @Override
        public String toString() {
            return "view entity " + viewEntityX
                    + " "
                    + viewEntityY
                    + " "
                    + viewEntityZ
                    + ", cull distance "
                    + cullDistance;
        }
    }
}
