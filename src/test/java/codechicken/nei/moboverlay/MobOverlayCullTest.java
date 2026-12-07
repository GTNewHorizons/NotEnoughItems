package codechicken.nei.moboverlay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import codechicken.nei.moboverlay.MobOverlayCull.CullShape;

/**
 * {@link MobOverlayCull#showsCell} is true only for a cell inside the cull distance.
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
            final MobOverlayBox box = cullCase.box;
            for (int move = 0; move < 20; move++) {
                final double MOVE_SPAN = 3;
                final double viewEntityX = cullCase.viewEntityX + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityY = cullCase.viewEntityY + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityZ = cullCase.viewEntityZ + (random.nextDouble() - 0.5) * MOVE_SPAN;
                if (cull.reachesPastCullDistance(viewEntityX, viewEntityY, viewEntityZ, cullCase.cullDistance, box)) {
                    continue;
                }

                for (int cell = 0; cell < 50; cell++) {
                    final int x = box.minX() - 2 + random.nextInt(box.maxX() - box.minX() + 4);
                    final int y = box.minY() - 2 + random.nextInt(box.maxY() - box.minY() + 4);
                    final int z = box.minZ() - 2 + random.nextInt(box.maxZ() - box.minZ() + 4);
                    final boolean isInBox = x >= box.minX() && x < box.maxX()
                            && y >= box.minY()
                            && y < box.maxY()
                            && z >= box.minZ()
                            && z < box.maxZ();
                    if (!(isInBox && cull.showsCell(x, y, z))) continue;

                    checkedCells++;
                    assertCellInsideCullDistance(cullCase, x, y, z, viewEntityX, viewEntityY, viewEntityZ);
                }
            }
        }
        assertTrue(checkedCells > 1000, "too few accepted cells: " + checkedCells);
    }

    @Test
    void moveUnderOneBlockKeepsCullWithinCullDistance() {
        final Random random = new Random(SEED);
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            for (int move = 0; move < 20; move++) {
                final double MAX_MOVE = 1 - 1e-9;
                final double moveX = random.nextDouble() * 2 - 1;
                final double moveY = random.nextDouble() * 2 - 1;
                final double moveZ = random.nextDouble() * 2 - 1;
                final double moveScale = random.nextDouble() * MAX_MOVE
                        / computeDistance(cullCase.shape, moveX, moveY, moveZ);
                final double viewEntityX = cullCase.viewEntityX + moveX * moveScale;
                final double viewEntityY = cullCase.viewEntityY + moveY * moveScale;
                final double viewEntityZ = cullCase.viewEntityZ + moveZ * moveScale;
                assertFalse(
                        cull.reachesPastCullDistance(
                                viewEntityX,
                                viewEntityY,
                                viewEntityZ,
                                cullCase.cullDistance,
                                cullCase.box),
                        cullCase.toString());
            }
        }
    }

    @Test
    void boxInsideCullRadiusGetsInfiniteCull() {
        final Random random = new Random(SEED);
        int infiniteCulls = 0;
        int finiteCulls = 0;
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            final MobOverlayBox box = cullCase.box;
            final double boxReach = computeBoxReach(
                    cullCase.shape,
                    box,
                    cullCase.viewEntityX,
                    cullCase.viewEntityY,
                    cullCase.viewEntityZ);
            if (Double.isFinite(cull.radius())) {
                finiteCulls++;
                assertTrue(boxReach >= cull.radius(), cullCase.toString());
                continue;
            }

            infiniteCulls++;
            assertTrue(boxReach < cullCase.cullDistance, cullCase.toString());
            for (int chunkX = box.minX() >> 4; chunkX <= (box.maxX() - 1) >> 4; chunkX++) {
                for (int chunkZ = box.minZ() >> 4; chunkZ <= (box.maxZ() - 1) >> 4; chunkZ++) {
                    assertEquals(
                            MobOverlayCull.ChunkCullStatus.INSIDE,
                            cull.classifyChunkCullStatus(chunkX, chunkZ, box.minY(), box.maxY()),
                            cullCase.toString());
                }
            }
        }
        assertTrue(infiniteCulls > 0 && finiteCulls > 0, infiniteCulls + " infinite, " + finiteCulls + " finite");
    }

    @Test
    void infiniteCullReachesPastCullDistanceOnceBoxCornerPassesIt() {
        final Random random = new Random(SEED);
        int pastCullDistanceMoves = 0;
        int withinCullDistanceMoves = 0;
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            if (Double.isFinite(cull.radius())) continue;

            for (int move = 0; move < 20; move++) {
                final double MOVE_SPAN = 16;
                final double viewEntityX = cullCase.viewEntityX + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityY = cullCase.viewEntityY + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final double viewEntityZ = cullCase.viewEntityZ + (random.nextDouble() - 0.5) * MOVE_SPAN;
                final boolean isCornerPastCullDistance = computeBoxReach(
                        cullCase.shape,
                        cullCase.box,
                        viewEntityX,
                        viewEntityY,
                        viewEntityZ) > cullCase.cullDistance;
                if (isCornerPastCullDistance) {
                    pastCullDistanceMoves++;
                } else {
                    withinCullDistanceMoves++;
                }
                assertEquals(
                        isCornerPastCullDistance,
                        cull.reachesPastCullDistance(
                                viewEntityX,
                                viewEntityY,
                                viewEntityZ,
                                cullCase.cullDistance,
                                cullCase.box),
                        cullCase.toString());
            }
        }
        assertTrue(
                pastCullDistanceMoves > 0 && withinCullDistanceMoves > 0,
                pastCullDistanceMoves + " past the cull distance, "
                        + withinCullDistanceMoves
                        + " within the cull distance");
    }

    @Test
    void chunkCullStatusAgreesWithEachCell() {
        final Random random = new Random(SEED);
        final int[] cullStatusCounts = new int[MobOverlayCull.ChunkCullStatus.values().length];
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            for (int chunk = 0; chunk < 4; chunk++) {
                final int chunkSpread = (int) Math.ceil(cullCase.cullDistance / 16) + 2;
                final int chunkX = ((int) Math.floor(cull.centerX()) >> 4) + random.nextInt(2 * chunkSpread)
                        - chunkSpread;
                final int chunkZ = ((int) Math.floor(cull.centerZ()) >> 4) + random.nextInt(2 * chunkSpread)
                        - chunkSpread;
                final int minY = (int) Math.floor(cull.centerY()) - random.nextInt((int) cullCase.cullDistance + 4);
                final int maxY = minY + 1 + random.nextInt(24);
                final MobOverlayCull.ChunkCullStatus cullStatus = cull
                        .classifyChunkCullStatus(chunkX, chunkZ, minY, maxY);
                cullStatusCounts[cullStatus.ordinal()]++;
                assertCullStatusMatchesCells(cull, cullStatus, chunkX, chunkZ, minY, maxY);
            }
        }
        for (MobOverlayCull.ChunkCullStatus cullStatus : MobOverlayCull.ChunkCullStatus.values()) {
            assertTrue(cullStatusCounts[cullStatus.ordinal()] > 0, "no chunk is " + cullStatus);
        }
    }

    @Test
    void newFiniteCullFallsShortOfOnlyLongerDistance() {
        final Random random = new Random(SEED);
        for (CullCase cullCase : generateCases(random)) {
            final MobOverlayCull cull = cullCase.createCull();
            assertFalse(cull.fallsShortOfCullDistance(cullCase.cullDistance), cullCase.toString());
            assertEquals(
                    Double.isFinite(cull.radius()),
                    cull.fallsShortOfCullDistance(cullCase.cullDistance * 2 + 8),
                    cullCase.toString());
        }
    }

    @Test
    void cellReachingRadiusIsOutside() {
        final double EPSILON = 1e-9;
        // the cell from (0, 0, 0) to (1, 1, 1) reaches 1 block above the center
        assertFalse(new MobOverlayCull(0.5, 0, 0.5, 1, CullShape.CYLINDER).showsCell(0, 0, 0));
        assertTrue(new MobOverlayCull(0.5, 0, 0.5, 1 + EPSILON, CullShape.CYLINDER).showsCell(0, 0, 0));
        // the cell from (2, 0, 3) to (3, 1, 4) reaches 5 blocks from the center, horizontally
        assertFalse(new MobOverlayCull(0, 0.5, 0, 5, CullShape.CYLINDER).showsCell(2, 0, 3));
        assertTrue(new MobOverlayCull(0, 0.5, 0, 5 + EPSILON, CullShape.CYLINDER).showsCell(2, 0, 3));
        // the cell from (0, 1, 1) to (1, 2, 2) reaches 3 blocks from the center
        assertFalse(new MobOverlayCull(0, 0, 0, 3, CullShape.SPHERE).showsCell(0, 1, 1));
        assertTrue(new MobOverlayCull(0, 0, 0, 3 + EPSILON, CullShape.SPHERE).showsCell(0, 1, 1));
    }

    @Test
    void groundCellUnderBlindnessFromPillarIsInsideCylinderOnly() {
        // fog end 5 under Blindness, and the eye of a player on a 2-block pillar
        final double CULL_DISTANCE = 5.5;
        final double EYE_HEIGHT = 3.62;
        final MobOverlayBox box = new MobOverlayBox(-32, -16, -32, 33, 17, 33);
        final MobOverlayCull sphere = MobOverlayCull
                .createCullAround(0.5, EYE_HEIGHT, 0.5, CULL_DISTANCE, CullShape.SPHERE, box);
        final MobOverlayCull cylinder = MobOverlayCull
                .createCullAround(0.5, EYE_HEIGHT, 0.5, CULL_DISTANCE, CullShape.CYLINDER, box);
        // the cell from (3, 0, 0) to (4, 1, 1) reaches 3.54 blocks horizontally, and down to the ground
        assertFalse(sphere.showsCell(3, 0, 0));
        assertTrue(cylinder.showsCell(3, 0, 0));
    }

    private static void assertCellInsideCullDistance(CullCase cullCase, int x, int y, int z, double viewEntityX,
            double viewEntityY, double viewEntityZ) {
        for (int cornerX = x; cornerX <= x + 1; cornerX++) {
            for (int cornerY = y; cornerY <= y + 1; cornerY++) {
                for (int cornerZ = z; cornerZ <= z + 1; cornerZ++) {
                    final double cornerDistance = computeDistance(
                            cullCase.shape,
                            cornerX - viewEntityX,
                            cornerY - viewEntityY,
                            cornerZ - viewEntityZ);
                    assertTrue(cornerDistance < cullCase.cullDistance, cornerX + " " + cornerY + " " + cornerZ);
                }
            }
        }
    }

    private static double computeBoxReach(CullShape shape, MobOverlayBox box, double x, double y, double z) {
        double reach = 0;
        for (int cornerX : new int[] { box.minX(), box.maxX() }) {
            for (int cornerY : new int[] { box.minY(), box.maxY() }) {
                for (int cornerZ : new int[] { box.minZ(), box.maxZ() }) {
                    reach = Math.max(reach, computeDistance(shape, cornerX - x, cornerY - y, cornerZ - z));
                }
            }
        }
        return reach;
    }

    private static double computeDistance(CullShape shape, double offsetX, double offsetY, double offsetZ) {
        return switch (shape) {
            case SPHERE -> Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            case CYLINDER -> Math.max(Math.hypot(offsetX, offsetZ), Math.abs(offsetY));
        };
    }

    private static void assertCullStatusMatchesCells(MobOverlayCull cull, MobOverlayCull.ChunkCullStatus cullStatus,
            int chunkX, int chunkZ, int minY, int maxY) {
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
        switch (cullStatus) {
            case INSIDE -> assertFalse(hasOutsideCell, cull.toString());
            case OUTSIDE -> assertFalse(hasInsideCell, cull.toString());
            case CROSSING -> {}
        }
    }

    private static List<CullCase> generateCases(Random random) {
        final List<CullCase> cases = new ArrayList<>();
        // boundary values of these kinds:
        // - cull distances at most the margin
        // - the cull distance under Blindness
        // - centers on block corners
        // - the smallest and the largest scan box
        for (CullShape shape : CullShape.values()) {
            for (double cullDistance : new double[] { 0.5, 1, 1.5, 2, 4, 5.5, 16, 32, 192.5, 1024 }) {
                for (int[] radii : new int[][] { { MobOverlayScan.MIN_RADIUS, MobOverlayScan.MIN_VERTICAL_RADIUS },
                        { MobOverlayScan.MAX_RADIUS, MobOverlayScan.MAX_VERTICAL_RADIUS } }) {
                    cases.add(new CullCase(0, 0, 0, cullDistance, shape, radii[0], radii[1], 0));
                    cases.add(new CullCase(0.5, 64.5, 0.5, cullDistance, shape, radii[0], radii[1], 0));
                    cases.add(new CullCase(-0.999, 12.25, -16, cullDistance, shape, radii[0], radii[1], 0));
                }
            }
            for (int i = 0; i < RANDOM_CASES; i++) {
                final int MAX_BOX_OFFSET = 4;
                cases.add(
                        new CullCase(
                                (random.nextDouble() - 0.5) * 2000,
                                random.nextDouble() * 256,
                                (random.nextDouble() - 0.5) * 2000,
                                1.5 + random.nextDouble() * 200,
                                shape,
                                MobOverlayScan.MIN_RADIUS
                                        + random.nextInt(MobOverlayScan.MAX_RADIUS - MobOverlayScan.MIN_RADIUS + 1),
                                MobOverlayScan.MIN_VERTICAL_RADIUS + random.nextInt(
                                        MobOverlayScan.MAX_VERTICAL_RADIUS - MobOverlayScan.MIN_VERTICAL_RADIUS + 1),
                                random.nextInt(2 * MAX_BOX_OFFSET + 1) - MAX_BOX_OFFSET));
            }
        }
        return cases;
    }

    private static final class CullCase {

        private final double viewEntityX;
        private final double viewEntityY;
        private final double viewEntityZ;
        private final double cullDistance;
        private final CullShape shape;
        private final MobOverlayBox box;

        /** The box has the shape of a {@link MobOverlayScan} box. */
        private CullCase(double viewEntityX, double viewEntityY, double viewEntityZ, double cullDistance,
                CullShape shape, int radius, int verticalRadius, int boxOffset) {
            this.viewEntityX = viewEntityX;
            this.viewEntityY = viewEntityY;
            this.viewEntityZ = viewEntityZ;
            this.cullDistance = cullDistance;
            this.shape = shape;
            final int minX = (int) Math.floor(viewEntityX) + boxOffset - radius;
            final int minY = (int) Math.floor(viewEntityY) - verticalRadius;
            final int minZ = (int) Math.floor(viewEntityZ) + boxOffset - radius;
            box = new MobOverlayBox(
                    minX,
                    minY,
                    minZ,
                    minX + 2 * radius + 1,
                    minY + 2 * verticalRadius + 1,
                    minZ + 2 * radius + 1);
        }

        private MobOverlayCull createCull() {
            return MobOverlayCull.createCullAround(viewEntityX, viewEntityY, viewEntityZ, cullDistance, shape, box);
        }

        @Override
        public String toString() {
            return "view entity " + viewEntityX
                    + " "
                    + viewEntityY
                    + " "
                    + viewEntityZ
                    + ", cull distance "
                    + cullDistance
                    + ", "
                    + shape
                    + ", "
                    + box;
        }
    }
}
