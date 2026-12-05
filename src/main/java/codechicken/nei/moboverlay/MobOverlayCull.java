package codechicken.nei.moboverlay;

import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Minecraft;
import net.minecraft.potion.Potion;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;

import cpw.mods.fml.common.Loader;

/** Culls the mob overlay to the distance and the chunks in which Angelica renders terrain. */
@Desugar
public record MobOverlayCull(double centerX, double centerY, double centerZ, double radius) {

    private static final double MARGIN = 1;

    public static double readCullDistance() {
        final Minecraft minecraft = Minecraft.getMinecraft();
        final double renderDistance = minecraft.gameSettings.renderDistanceChunks * MobOverlayScan.CHUNK_WIDTH;
        // Angelica renders terrain past the fog end while a shader pack is in use. Terrain past a few blocks is black
        // in the Blindness fog of the Complementary shader pack, and the player would see a mark past the fog end
        // through the fog.
        if (isShaderPackInUse() && !minecraft.renderViewEntity.isPotionActive(Potion.blindness)) return renderDistance;

        final double fogDistance = Math.floor(GL11.glGetFloat(GL11.GL_FOG_END)) + 0.5;
        return Math.min(renderDistance, fogDistance);
    }

    private static boolean isShaderPackInUse() {
        return Loader.isModLoaded("angelica") && IrisApi.getInstance().isShaderPackInUse();
    }

    /**
     * Celeritas renders a chunk only when the chunk and the 8 chunks around the chunk are loaded on the client ({@code
     * ChunkTrackerImpl.canChunkRender()}).
     */
    public static boolean isTerrainRendered(World world, int chunkX, int chunkZ) {
        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                // the client returns an empty chunk for a chunk that isn't loaded
                if (world.getChunkFromChunkCoords(chunkX + offsetX, chunkZ + offsetZ).isEmpty()) return false;
            }
        }
        return true;
    }

    public static MobOverlayCull createCullAround(double viewEntityX, double viewEntityY, double viewEntityZ,
            double cullDistance, MobOverlayBox box) {
        final MobOverlayCull cull = new MobOverlayCull(
                viewEntityX,
                viewEntityY,
                viewEntityZ,
                computeRadius(cullDistance));
        final boolean isBoxInsideCull = cull
                .containsBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        return isBoxInsideCull ? new MobOverlayCull(viewEntityX, viewEntityY, viewEntityZ, Double.POSITIVE_INFINITY)
                : cull;
    }

    public boolean reachesPastCullDistance(double viewEntityX, double viewEntityY, double viewEntityZ,
            double cullDistance, MobOverlayBox box) {
        final boolean isEmpty = radius == 0;
        if (isEmpty) return false;

        // a shown cell is inside both the cull and the box
        final double horizontalReach = Math.min(
                Math.hypot(centerX - viewEntityX, centerZ - viewEntityZ) + radius,
                Math.hypot(
                        computeFarthestDistance(box.minX(), box.maxX(), viewEntityX),
                        computeFarthestDistance(box.minZ(), box.maxZ(), viewEntityZ)));
        final double verticalReach = Math.min(
                Math.abs(centerY - viewEntityY) + radius,
                computeFarthestDistance(box.minY(), box.maxY(), viewEntityY));
        return horizontalReach > cullDistance || verticalReach > cullDistance;
    }

    public boolean fallsShortOfCullDistance(double cullDistance) {
        return computeRadius(cullDistance) - radius > MARGIN;
    }

    public boolean showsCell(int x, int y, int z) {
        return containsBox(x, y, z, x + 1, y + 1, z + 1);
    }

    public ChunkCullStatus classifyChunkCullStatus(int chunkX, int chunkZ, int minY, int maxY) {
        final int minX = chunkX << MobOverlayScan.CHUNK_SHIFT;
        final int minZ = chunkZ << MobOverlayScan.CHUNK_SHIFT;
        final int maxX = minX + MobOverlayScan.CHUNK_WIDTH;
        final int maxZ = minZ + MobOverlayScan.CHUNK_WIDTH;
        if (containsBox(minX, minY, minZ, maxX, maxY, maxZ)) return ChunkCullStatus.INSIDE;

        final double nearestX = computeNearestDistance(minX, maxX, centerX);
        final double nearestZ = computeNearestDistance(minZ, maxZ, centerZ);
        final boolean isOutside = nearestX * nearestX + nearestZ * nearestZ >= radius * radius
                || computeNearestDistance(minY, maxY, centerY) >= radius;
        return isOutside ? ChunkCullStatus.OUTSIDE : ChunkCullStatus.CROSSING;
    }

    private boolean containsBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        final double farthestX = computeFarthestDistance(minX, maxX, centerX);
        final double farthestZ = computeFarthestDistance(minZ, maxZ, centerZ);
        return farthestX * farthestX + farthestZ * farthestZ < radius * radius
                && computeFarthestDistance(minY, maxY, centerY) < radius;
    }

    private static double computeRadius(double cullDistance) {
        return Math.max(0, cullDistance - MARGIN);
    }

    private static double computeFarthestDistance(int min, int max, double center) {
        return Math.max(Math.abs(min - center), Math.abs(max - center));
    }

    private static double computeNearestDistance(int min, int max, double center) {
        return Math.max(0, Math.max(min - center, center - max));
    }

    public enum ChunkCullStatus {
        INSIDE,
        OUTSIDE,
        CROSSING
    }
}
