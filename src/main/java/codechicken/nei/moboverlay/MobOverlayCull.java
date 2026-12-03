package codechicken.nei.moboverlay;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;

/**
 * {@code MobOverlayCull} is a vertical cylinder with a half-height equal to the radius. The mob overlay renders a mark
 * only inside the cylinder. Angelica doesn't render terrain past {@link #readCullDistance}, and where terrain isn't
 * rendered, a mark behind the terrain passes the depth test.
 */
@Desugar
public record MobOverlayCull(double centreX, double centreY, double centreZ, double radius) {

    /**
     * Angelica renders a terrain section when the horizontal distance and the vertical distance from the camera to the
     * nearest point of the section are less than both the render distance and the fog end. When a shader pack is
     * active, Angelica doesn't test the fog end, and the overlay leaves out marks on rendered terrain past the fog end.
     */
    public static double readCullDistance() {
        // Celeritas renders terrain up to `glGetInteger(GL_FOG_END) + 0.5` blocks away. `glGetInteger()` rounds the fog
        // end to the nearest integer, and `Math.floor()` of the fog end is at most the rounded fog end.
        final double fogDistance = Math.floor(GL11.glGetFloat(GL11.GL_FOG_END)) + 0.5;
        return Math.min(
                Minecraft.getMinecraft().gameSettings.renderDistanceChunks * MobOverlayScan.CHUNK_WIDTH,
                fogDistance);
    }

    public static MobOverlayCull createAround(double cameraX, double cameraY, double cameraZ, double cullDistance) {
        return new MobOverlayCull(cameraX, cameraY, cameraZ, computeRadius(cullDistance));
    }

    public boolean reachesPastTerrain(double cameraX, double cameraY, double cameraZ, double cullDistance) {
        final boolean isEmpty = radius == 0;
        if (isEmpty) return false;

        final double horizontalDistance = Math.hypot(centreX - cameraX, centreZ - cameraZ);
        return horizontalDistance + radius > cullDistance || Math.abs(centreY - cameraY) + radius > cullDistance;
    }

    public boolean fallsShortOfTerrain(double cullDistance) {
        return computeRadius(cullDistance) - radius > computeMargin(cullDistance);
    }

    public boolean containsCell(int x, int y, int z) {
        return containsBox(x, y, z, x + 1, y + 1, z + 1);
    }

    public ChunkCover classifyChunk(int chunkX, int chunkZ, int minY, int maxY) {
        final int minX = chunkX << MobOverlayScan.CHUNK_SHIFT;
        final int minZ = chunkZ << MobOverlayScan.CHUNK_SHIFT;
        final int maxX = minX + MobOverlayScan.CHUNK_WIDTH;
        final int maxZ = minZ + MobOverlayScan.CHUNK_WIDTH;
        if (containsBox(minX, minY, minZ, maxX, maxY, maxZ)) return ChunkCover.INSIDE;

        final double nearestX = computeNearest(minX, maxX, centreX);
        final double nearestZ = computeNearest(minZ, maxZ, centreZ);
        final boolean isApart = nearestX * nearestX + nearestZ * nearestZ >= radius * radius
                || computeNearest(minY, maxY, centreY) >= radius;
        return isApart ? ChunkCover.OUTSIDE : ChunkCover.CROSSING;
    }

    private boolean containsBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        final double farthestX = computeFarthest(minX, maxX, centreX);
        final double farthestZ = computeFarthest(minZ, maxZ, centreZ);
        return farthestX * farthestX + farthestZ * farthestZ < radius * radius
                && computeFarthest(minY, maxY, centreY) < radius;
    }

    private static double computeRadius(double cullDistance) {
        return Math.max(0, cullDistance - computeMargin(cullDistance));
    }

    private static double computeMargin(double cullDistance) {
        // a new cull doesn't reach past the terrain while the camera moves less than the margin
        final double MIN_MARGIN = 2;
        final double MARGIN_SHARE = 1.0 / 8;
        return Math.max(MIN_MARGIN, cullDistance * MARGIN_SHARE);
    }

    private static double computeFarthest(int min, int max, double centre) {
        return Math.max(Math.abs(min - centre), Math.abs(max - centre));
    }

    private static double computeNearest(int min, int max, double centre) {
        return Math.max(0, Math.max(min - centre, centre - max));
    }

    /** {@link #classifyChunk} returns the part of a chunk column inside the cull. */
    public enum ChunkCover {
        INSIDE,
        OUTSIDE,
        CROSSING
    }
}
