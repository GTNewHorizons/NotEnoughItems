package codechicken.nei;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.lwjgl.opengl.GL11;

import com.cardinalstar.cubicchunks.world.api.IMinMaxHeight;

import codechicken.nei.KeyManager.IKeyStateTracker;
import codechicken.nei.moboverlay.MobOverlayBox;
import codechicken.nei.moboverlay.MobOverlayCull;
import codechicken.nei.moboverlay.MobOverlayDisplayList;
import codechicken.nei.moboverlay.MobOverlayFace;
import codechicken.nei.moboverlay.MobOverlayScan;
import codechicken.nei.moboverlay.MobOverlayStyle;
import cpw.mods.fml.relauncher.ReflectionHelper;

public class WorldOverlayRenderer implements IKeyStateTracker {

    public static int chunkOverlay = 0;

    public static int mobOverlay = 0;
    private static final MobOverlayScan MOB_OVERLAY_SCAN = new MobOverlayScan();
    private static final MobOverlayFace MARKED_FACE = new MobOverlayFace();
    private static final MobOverlayDisplayList MOB_OVERLAY_LIST = new MobOverlayDisplayList();
    private static final byte[] COLUMN_SPAWN_MARKS = new byte[2 * MobOverlayScan.MAX_VERTICAL_RADIUS + 1];

    public static void reset() {
        mobOverlay = 0;
        chunkOverlay = 0;
    }

    public static void onWorldUnload() {
        MOB_OVERLAY_SCAN.clear();
        MOB_OVERLAY_LIST.delete();
    }

    public static void onChunkLoadChange(Chunk chunk) {
        MOB_OVERLAY_SCAN.markChunkLoadChange(chunk.worldObj, chunk.xPosition, chunk.zPosition);
    }

    @Override
    public void tickKeyStates() {
        if (Minecraft.getMinecraft().currentScreen != null) return;

        if (KeyManager.isPressed("world.moboverlay")) {
            mobOverlay = (mobOverlay + 1) % 2;
            NEIClientUtils
                    .printChatMessage(new ChatComponentText(NEIClientUtils.translate("chat.moboverlay." + mobOverlay)));
        }

        if (KeyManager.isPressed("world.chunkoverlay")) {
            chunkOverlay = (chunkOverlay + 1) % (NEIModContainer.isGT5Loaded() ? 4 : 3);
            // 0-2 (or 3 with gt)
            NEIClientUtils.printChatMessage(
                    new ChatComponentText(NEIClientUtils.translate("chat.chunkoverlay." + chunkOverlay)));
        }

    }

    public static void render(float partialTicks) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_LINE_BIT);
        GL11.glPushMatrix();
        Entity entity = Minecraft.getMinecraft().renderViewEntity;

        double viewEntityX = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks;
        double viewEntityY = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks;
        double viewEntityZ = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks;

        int originX = (int) viewEntityX;
        int originY = (int) viewEntityY;
        int originZ = (int) viewEntityZ;

        GL11.glTranslated(-viewEntityX + originX, -viewEntityY + originY, -viewEntityZ + originZ);

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        renderChunkBounds(entity, originX, originY, originZ);
        renderMobSpawnOverlay(entity, viewEntityX, viewEntityY, viewEntityZ);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static void renderMobSpawnOverlay(Entity entity, double viewEntityX, double viewEntityY,
            double viewEntityZ) {
        if (mobOverlay == 0) {
            MOB_OVERLAY_SCAN.clear();
            MOB_OVERLAY_LIST.delete();
            return;
        }

        MOB_OVERLAY_SCAN.update(
                entity,
                NEIClientConfig.getIntSetting("world.overlays.mobOverlayRadius"),
                NEIClientConfig.getIntSetting("world.overlays.mobOverlayVerticalRadius"));
        final MobOverlayStyle style = MobOverlayStyle
                .parseStyle(NEIClientConfig.getSetting("world.overlays.mobOverlayStyle").getValue());
        final long worldTicks = entity.worldObj.getTotalWorldTime();
        final double cullDistance = MobOverlayCull.readCullDistance();
        final MobOverlayCull cull = MOB_OVERLAY_LIST.getCompiledCull();
        final boolean isPastTerrain = cull == null || cull.reachesPastTerrain(
                viewEntityX,
                viewEntityY,
                viewEntityZ,
                cullDistance,
                MOB_OVERLAY_LIST.getCompiledBox());
        final boolean isShortOfTerrain = !isPastTerrain && cull.fallsShortOfTerrain(cullDistance);
        if (isPastTerrain || MOB_OVERLAY_LIST.isCompileDue(MOB_OVERLAY_SCAN, style, worldTicks, isShortOfTerrain)) {
            final MobOverlayBox box = MOB_OVERLAY_SCAN.createBox();
            final boolean needsNewCull = cull == null || isShortOfTerrain
                    || cull.reachesPastTerrain(viewEntityX, viewEntityY, viewEntityZ, cullDistance, box);
            // Angelica measures the distance to terrain from the view entity's position
            final MobOverlayCull newCull = needsNewCull
                    ? MobOverlayCull.createAround(viewEntityX, viewEntityY, viewEntityZ, cullDistance, box)
                    : cull;
            compileMobOverlayList(style, worldTicks, newCull, box, entity.worldObj);
        }

        beginMobOverlayDraw(style);
        MOB_OVERLAY_LIST.draw((int) viewEntityX, (int) viewEntityY, (int) viewEntityZ);
    }

    private static void compileMobOverlayList(MobOverlayStyle style, long worldTicks, MobOverlayCull cull,
            MobOverlayBox box, World world) {
        MOB_OVERLAY_LIST.beginCompile(MOB_OVERLAY_SCAN, box, style, worldTicks, cull);
        for (int chunkX = MOB_OVERLAY_SCAN.getMinChunkX(); chunkX <= MOB_OVERLAY_SCAN.getMaxChunkX(); chunkX++) {
            for (int chunkZ = MOB_OVERLAY_SCAN.getMinChunkZ(); chunkZ <= MOB_OVERLAY_SCAN.getMaxChunkZ(); chunkZ++) {
                final MobOverlayCull.ChunkCover cover = cull.classifyChunk(chunkX, chunkZ, box.minY(), box.maxY());
                if (!MOB_OVERLAY_LIST.beginStaleChunk(MOB_OVERLAY_SCAN, chunkX, chunkZ, cover)) continue;

                final boolean hasChunkFaces = MobOverlayCull.isTerrainRendered(world, chunkX, chunkZ)
                        && compileChunkFaces(style, cull, cover, chunkX, chunkZ);
                MOB_OVERLAY_LIST.endChunk(hasChunkFaces);
            }
        }
        MOB_OVERLAY_LIST.endCompile(MOB_OVERLAY_SCAN);
    }

    private static boolean compileChunkFaces(MobOverlayStyle style, MobOverlayCull cull,
            MobOverlayCull.ChunkCover cover, int chunkX, int chunkZ) {
        final float alpha = style.computeAlpha();
        final Tessellator tessellator = Tessellator.instance;
        final int cornerX = chunkX << MobOverlayScan.CHUNK_SHIFT;
        final int cornerZ = chunkZ << MobOverlayScan.CHUNK_SHIFT;
        final int minX = MOB_OVERLAY_SCAN.getMinX();
        final int minZ = MOB_OVERLAY_SCAN.getMinZ();
        final int minY = MOB_OVERLAY_SCAN.getMinY();
        final int width = MOB_OVERLAY_SCAN.getWidth();
        final int height = MOB_OVERLAY_SCAN.getHeight();
        if (cover == MobOverlayCull.ChunkCover.OUTSIDE) return false;

        final int firstBoxX = Math.max(cornerX - minX, 0);
        final int endBoxX = Math.min(cornerX + MobOverlayScan.CHUNK_WIDTH - minX, width);
        final int firstBoxZ = Math.max(cornerZ - minZ, 0);
        final int endBoxZ = Math.min(cornerZ + MobOverlayScan.CHUNK_WIDTH - minZ, width);
        boolean hasFaces = false;
        tessellator.startDrawing(style.glPrimitive);
        for (int boxX = firstBoxX; boxX < endBoxX; boxX++) {
            for (int boxZ = firstBoxZ; boxZ < endBoxZ; boxZ++) {
                MOB_OVERLAY_SCAN.readColumn(boxX, boxZ, COLUMN_SPAWN_MARKS);
                for (int boxY = 0; boxY < height; boxY++) {
                    final byte spawnMode = MobOverlayScan.extractSpawnMode(COLUMN_SPAWN_MARKS[boxY]);
                    if (spawnMode == MobOverlayScan.NO_SPAWN) continue;
                    if (cover == MobOverlayCull.ChunkCover.CROSSING
                            && !cull.showsCell(minX + boxX, minY + boxY, minZ + boxZ)) {
                        continue;
                    }

                    MARKED_FACE.moveTo(
                            minX + boxX - cornerX,
                            boxY + MobOverlayScan.computeOverlayYOffset(COLUMN_SPAWN_MARKS[boxY]),
                            minZ + boxZ - cornerZ);
                    if (style.needsNeighbourSpawnModes()) {
                        loadNeighbourSpawnModes(cull, boxX, boxY, boxZ);
                    } else {
                        MARKED_FACE.setNeighbourSpawnMode(0, 0, spawnMode);
                    }
                    MARKED_FACE.applyColor(style.colouring, alpha);
                    style.addVertices(MARKED_FACE);
                    hasFaces = true;
                }
            }
        }
        tessellator.draw();
        return hasFaces;
    }

    private static void beginMobOverlayDraw(MobOverlayStyle style) {
        final ResourceLocation texture = style.texture;
        if (texture == null) {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        } else {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        }
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glLineWidth(1.5F);
        // the outline of `MobOverlayStyle.CONNECTED` lies in the plane of the tint. When depth writes are on, the depth
        // test discards most of the outline
        GL11.glDepthMask(false);
    }

    private static void loadNeighbourSpawnModes(MobOverlayCull cull, int boxX, int boxY, int boxZ) {
        final int width = MOB_OVERLAY_SCAN.getWidth();
        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                final int neighbourBoxX = boxX + offsetX;
                final int neighbourBoxZ = boxZ + offsetZ;
                final boolean isInScan = neighbourBoxX >= 0 && neighbourBoxX < width
                        && neighbourBoxZ >= 0
                        && neighbourBoxZ < width;
                // the outline of a cell depends on the spawn mode of each neighbour, so a neighbour past the cull is
                // `OUTSIDE_SCAN`
                final boolean isShown = isInScan && cull.showsCell(
                        MOB_OVERLAY_SCAN.getMinX() + neighbourBoxX,
                        MOB_OVERLAY_SCAN.getMinY() + boxY,
                        MOB_OVERLAY_SCAN.getMinZ() + neighbourBoxZ);
                final byte spawnMode = isShown ? MOB_OVERLAY_SCAN.readSpawnMode(neighbourBoxX, boxY, neighbourBoxZ)
                        : MobOverlayFace.OUTSIDE_SCAN;
                MARKED_FACE.setNeighbourSpawnMode(offsetX, offsetZ, spawnMode);
            }
        }
    }

    private static void renderChunkBounds(Entity entity, int intOffsetX, int intOffsetY, int intOffsetZ) {
        if (chunkOverlay == 0) return;

        int worldMinY = worldMinHeight(entity.worldObj);
        int worldMaxY = worldMaxHeight(entity.worldObj);

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glLineWidth(1.5F);

        final Tessellator tess = Tessellator.instance;
        tess.startDrawing(GL11.GL_LINES);

        for (int cx = -4; cx <= 4; cx++) for (int cz = -4; cz <= 4; cz++) {
            double x1 = ((entity.chunkCoordX + cx) << 4) - intOffsetX;
            double z1 = ((entity.chunkCoordZ + cz) << 4) - intOffsetZ;
            double x2 = x1 + 16;
            double z2 = z1 + 16;

            double dy = 128;
            double y1 = Math.floor(entity.posY - dy / 2);
            double y2 = y1 + dy;
            if (y1 < worldMinY) {
                y1 = worldMinY;
                y2 = worldMinY + dy;
            }
            if (y2 > worldMaxY) {
                y2 = worldMaxY;
                y1 = Math.max(worldMaxY - dy, worldMinY);
            }

            y1 -= intOffsetY;
            y2 -= intOffsetY;

            double dist = Math.pow(1.5, -(cx * cx + cz * cz));

            tess.setColorRGBA_F(0.9F, 0, 0, (float) dist);
            if (cx >= 0 && cz >= 0) {
                tess.addVertex(x2, y1, z2);
                tess.addVertex(x2, y2, z2);
            }
            if (cx >= 0 && cz <= 0) {
                tess.addVertex(x2, y1, z1);
                tess.addVertex(x2, y2, z1);
            }
            if (cx <= 0 && cz >= 0) {
                tess.addVertex(x1, y1, z2);
                tess.addVertex(x1, y2, z2);
            }
            if (cx <= 0 && cz <= 0) {
                tess.addVertex(x1, y1, z1);
                tess.addVertex(x1, y2, z1);
            }

            if (NEIModContainer.isCCLoaded()) {
                tess.setColorRGBA_F(0, 0.5F, 0.9F, (float) dist * 0.5F);
                int cubeBase = (int) Math.floor((y1 + intOffsetY) / 16.0) * 16;
                for (int cubeY = cubeBase; cubeY <= y2 + intOffsetY; cubeY += 16) {
                    double ry = cubeY - intOffsetY;
                    tess.addVertex(x1, ry, z1);
                    tess.addVertex(x2, ry, z1);
                    tess.addVertex(x1, ry, z2);
                    tess.addVertex(x2, ry, z2);
                    tess.addVertex(x1, ry, z1);
                    tess.addVertex(x1, ry, z2);
                    tess.addVertex(x2, ry, z1);
                    tess.addVertex(x2, ry, z2);
                }
            }

            if (cx == 0 && cz == 0) {
                if (chunkOverlay == 2) {
                    dy = 32;
                    y1 = Math.floor(entity.posY - dy / 2);
                    y2 = y1 + dy;
                    if (y1 < worldMinY) {
                        y1 = worldMinY;
                        y2 = worldMinY + dy;
                    }
                    if (y2 > worldMaxY) {
                        y2 = worldMaxY;
                        y1 = Math.max(worldMaxY - dy, worldMinY);
                    }

                    y1 -= intOffsetY;
                    y2 -= intOffsetY;
                    double centerX = (x1 + x2) / 2;
                    double centerZ = (z1 + z2) / 2;

                    tess.setColorRGBA_F(0.9F, 0.9F, 0, (float) dist);
                    tess.addVertex(centerX, y1, centerZ);
                    tess.addVertex(centerX, y2, centerZ);

                    tess.setColorRGBA_F(0, 0.9F, 0, 0.4F);
                    for (double y = (int) y1; y <= y2; y++) {
                        tess.addVertex(x2, y, z1);
                        tess.addVertex(x2, y, z2);
                        tess.addVertex(x1, y, z1);
                        tess.addVertex(x1, y, z2);
                        tess.addVertex(x1, y, z2);
                        tess.addVertex(x2, y, z2);
                        tess.addVertex(x1, y, z1);
                        tess.addVertex(x2, y, z1);
                    }
                    for (double h = 1; h <= 15; h++) {
                        tess.addVertex(x1 + h, y1, z1);
                        tess.addVertex(x1 + h, y2, z1);
                        tess.addVertex(x1 + h, y1, z2);
                        tess.addVertex(x1 + h, y2, z2);
                        tess.addVertex(x1, y1, z1 + h);
                        tess.addVertex(x1, y2, z1 + h);
                        tess.addVertex(x2, y1, z1 + h);
                        tess.addVertex(x2, y2, z1 + h);
                    }
                } else if (chunkOverlay == 3) {
                    int gx1;
                    int gz1;
                    if (getOregenPatternName().equals("EQUAL_SPACING")) {
                        // gt oregen uses new regular pattern
                        gx1 = ((Math.floorDiv(entity.chunkCoordX, 3) * 3) << 4) - intOffsetX;
                        gz1 = ((Math.floorDiv(entity.chunkCoordZ, 3) * 3) << 4) - intOffsetZ;
                    } else {
                        // gt oregen uses old bugged pattern
                        gx1 = (((entity.chunkCoordX < 0 ? entity.chunkCoordX - 3 : entity.chunkCoordX) / 3 * 3) << 4)
                                - intOffsetX;
                        gz1 = (((entity.chunkCoordZ < 0 ? entity.chunkCoordZ - 3 : entity.chunkCoordZ) / 3 * 3) << 4)
                                - intOffsetZ;
                        if (entity.chunkCoordX < 0) {
                            gx1 += 16;
                        }
                        if (entity.chunkCoordZ < 0) {
                            gz1 += 16;
                        }
                    }
                    int gx2 = gx1 + 48;
                    int gz2 = gz1 + 48;

                    tess.setColorRGBA_F(0, 0.9F, 0, 0.4F);
                    for (double y = (int) y1; y <= y2; y++) {
                        tess.addVertex(gx2, y, gz1);
                        tess.addVertex(gx2, y, gz2);
                        tess.addVertex(gx1, y, gz1);
                        tess.addVertex(gx1, y, gz2);
                        tess.addVertex(gx1, y, gz2);
                        tess.addVertex(gx2, y, gz2);
                        tess.addVertex(gx1, y, gz1);
                        tess.addVertex(gx2, y, gz1);
                    }
                    for (double h = 4; h <= 44; h += 4) {
                        if (h % 16 == 0) {
                            continue;
                        }
                        tess.addVertex(gx1 + h, y1, gz1);
                        tess.addVertex(gx1 + h, y2, gz1);
                        tess.addVertex(gx1 + h, y1, gz2);
                        tess.addVertex(gx1 + h, y2, gz2);
                        tess.addVertex(gx1, y1, gz1 + h);
                        tess.addVertex(gx1, y2, gz1 + h);
                        tess.addVertex(gx2, y1, gz1 + h);
                        tess.addVertex(gx2, y2, gz1 + h);
                    }

                    tess.setColorRGBA_F(0, 0, 0.9F, 0.4F);
                    gx1 += 23;
                    gz1 += 23;
                    gx2 = gx1 + 1;
                    gz2 = gz1 + 1;

                    tess.addVertex(gx1, y1, gz1);
                    tess.addVertex(gx1, y2, gz1);
                    tess.addVertex(gx2, y1, gz1);
                    tess.addVertex(gx2, y2, gz1);
                    tess.addVertex(gx1, y1, gz2);
                    tess.addVertex(gx1, y2, gz2);
                    tess.addVertex(gx2, y1, gz2);
                    tess.addVertex(gx2, y2, gz2);
                }
            }
        }

        tess.draw();
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }

    private static int worldMinHeight(World world) {
        if (NEIModContainer.isCCLoaded() && world instanceof IMinMaxHeight worldHeights) {
            return worldHeights.getMinHeight();
        } else {
            return 0;
        }
    }

    private static int worldMaxHeight(World world) {
        if (NEIModContainer.isCCLoaded() && world instanceof IMinMaxHeight worldHeights) {
            return worldHeights.getMaxHeight();
        } else {
            return world.getHeight();
        }
    }

    private static Callable<String> oregenPatternReader;

    private static String getOregenPatternName() {
        if (oregenPatternReader == null) {
            oregenPatternReader = resolveOregenPatternReader();
        }
        try {
            return oregenPatternReader.call();
        } catch (Exception ignored) {
            return "AXISSYMMETRICAL";
        }
    }

    private static Callable<String> resolveOregenPatternReader() {
        try {
            final Class<?> gtWorldGenerator = ReflectionHelper.getClass(
                    WorldOverlayRenderer.class.getClassLoader(),
                    "gregtech.common.GTWorldgenerator",
                    "gregtech.common.GT_Worldgenerator");

            try {
                // GT5-Unofficial >= 5.09.54.29 support
                final Method accessor = gtWorldGenerator.getMethod("getOregenPattern");
                return () -> ((Enum<?>) accessor.invoke(null)).name();
            } catch (NoSuchMethodException legacy) {
                // Older GT
                final Field oregenPattern = gtWorldGenerator.getDeclaredField("oregenPattern");
                oregenPattern.setAccessible(true);
                return () -> ((Enum<?>) oregenPattern.get(null)).name();
            }
        } catch (Exception ignored) {
            return () -> "AXISSYMMETRICAL";
        }
    }

    public static void load() {
        KeyManager.trackers.add(new WorldOverlayRenderer());
    }
}
