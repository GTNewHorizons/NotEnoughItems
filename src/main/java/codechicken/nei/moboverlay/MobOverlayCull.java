package codechicken.nei.moboverlay;

import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Minecraft;
import net.minecraft.potion.Potion;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.angelica.config.AngelicaConfig;

import codechicken.nei.NEIModContainer;

/** Culls the mob overlay to the distance and the chunks in which the client renders terrain. */
@Desugar
public record MobOverlayCull(double centerX, double centerY, double centerZ, double radius, CullShape shape) {

    private static final double MARGIN = 1;

    public static double readCullDistance() {
        final double renderDistance = Minecraft.getMinecraft().gameSettings.renderDistanceChunks
                * MobOverlayScan.CHUNK_WIDTH;
        // eye-plane fog is lighter at the edge of the screen. If the cull were a sphere at the fog end, `showsCell()`
        // would return false for marks on terrain that the player sees there.
        if (rendersTerrainPastFogEnd() || !isFogRadial()) return renderDistance;

        final double fogDistance = Math.floor(GL11.glGetFloat(GL11.GL_FOG_END)) + 0.5;
        return Math.min(renderDistance, fogDistance);
    }

    public static CullShape readCullShape() {
        // Celeritas skips each chunk section outside a cylinder of the render distance
        // (`OcclusionCuller.isWithinRenderDistance()`). Angelica's fog and radial vanilla fog are spheres.
        return rendersTerrainPastFogEnd() ? CullShape.CYLINDER : CullShape.SPHERE;
    }

    private static boolean rendersTerrainPastFogEnd() {
        // Terrain past a few blocks is black in the Blindness fog of the Complementary shader pack, and the player
        // would see a mark past the fog end through the fog.
        return isShaderPackInUse() && !Minecraft.getMinecraft().renderViewEntity.isPotionActive(Potion.blindness);
    }

    public static boolean isShaderPackInUse() {
        return NEIModContainer.isAngelicaLoaded() && IrisApi.getInstance().isShaderPackInUse();
    }

    private static boolean isFogRadial() {
        // vanilla `setupFog()` sets `GL_EYE_RADIAL_NV` only when the driver has `GL_NV_fog_distance`
        return NEIModContainer.isAngelicaLoaded() || GLContext.getCapabilities().GL_NV_fog_distance;
    }

    public static boolean isOverlayHiddenByFog() {
        // vanilla `setupFog()` sets `GL_EXP` fog when the player is in water, lava, or a cloud
        return GL11.glGetInteger(GL11.GL_FOG_MODE) != GL11.GL_LINEAR;
    }

    /**
     * Celeritas renders a chunk only when the chunk and the 8 chunks around the chunk are loaded on the client ({@code
     * ChunkTrackerImpl.canChunkRender()}). Vanilla {@code WorldRenderer.updateRenderer()} builds the mesh of a loaded
     * chunk without a check of the chunks around the chunk.
     */
    public static boolean isTerrainRendered(World world, int chunkX, int chunkZ) {
        final int neighborReach = needsLoadedNeighborChunks() ? 1 : 0;
        for (int offsetX = -neighborReach; offsetX <= neighborReach; offsetX++) {
            for (int offsetZ = -neighborReach; offsetZ <= neighborReach; offsetZ++) {
                // the client returns an empty chunk for a chunk that isn't loaded
                if (world.getChunkFromChunkCoords(chunkX + offsetX, chunkZ + offsetZ).isEmpty()) return false;
            }
        }
        return true;
    }

    public static boolean needsLoadedNeighborChunks() {
        return NEIModContainer.isAngelicaLoaded() && !AngelicaConfig.useVanillaChunkTracking;
    }

    public static MobOverlayCull createCullAround(double viewEntityX, double viewEntityY, double viewEntityZ,
            double cullDistance, CullShape shape, MobOverlayBox box) {
        final MobOverlayCull cull = new MobOverlayCull(
                viewEntityX,
                viewEntityY,
                viewEntityZ,
                computeRadius(cullDistance),
                shape);
        final boolean isBoxInsideCull = cull
                .containsBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        return isBoxInsideCull
                ? new MobOverlayCull(viewEntityX, viewEntityY, viewEntityZ, Double.POSITIVE_INFINITY, shape)
                : cull;
    }

    public boolean reachesPastCullDistance(double viewEntityX, double viewEntityY, double viewEntityZ,
            double cullDistance, MobOverlayBox box) {
        final boolean isEmpty = radius == 0;
        if (isEmpty) return false;

        // a shown cell is inside both the cull and the box
        final double reach = Math.min(
                shape.computeDistance(centerX - viewEntityX, centerY - viewEntityY, centerZ - viewEntityZ) + radius,
                shape.computeDistance(
                        computeFarthestDistance(box.minX(), box.maxX(), viewEntityX),
                        computeFarthestDistance(box.minY(), box.maxY(), viewEntityY),
                        computeFarthestDistance(box.minZ(), box.maxZ(), viewEntityZ)));
        return reach > cullDistance;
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

        final double nearestDistance = shape.computeDistance(
                computeNearestDistance(minX, maxX, centerX),
                computeNearestDistance(minY, maxY, centerY),
                computeNearestDistance(minZ, maxZ, centerZ));
        return nearestDistance >= radius ? ChunkCullStatus.OUTSIDE : ChunkCullStatus.CROSSING;
    }

    private boolean containsBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        final double farthestDistance = shape.computeDistance(
                computeFarthestDistance(minX, maxX, centerX),
                computeFarthestDistance(minY, maxY, centerY),
                computeFarthestDistance(minZ, maxZ, centerZ));
        return farthestDistance < radius;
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

    public enum CullShape {

        SPHERE {

            @Override
            double computeDistance(double offsetX, double offsetY, double offsetZ) {
                return Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            }
        },
        CYLINDER {

            @Override
            double computeDistance(double offsetX, double offsetY, double offsetZ) {
                return Math.max(Math.sqrt(offsetX * offsetX + offsetZ * offsetZ), Math.abs(offsetY));
            }
        };

        abstract double computeDistance(double offsetX, double offsetY, double offsetZ);
    }

    public enum ChunkCullStatus {
        INSIDE,
        OUTSIDE,
        CROSSING
    }
}
