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

import codechicken.lib.math.MathHelper;
import codechicken.nei.KeyManager.IKeyStateTracker;
import codechicken.nei.moboverlay.MobOverlayBox;
import codechicken.nei.moboverlay.MobOverlayCull;
import codechicken.nei.moboverlay.MobOverlayDisplayList;
import codechicken.nei.moboverlay.MobOverlayFace;
import codechicken.nei.moboverlay.MobOverlayLook;
import codechicken.nei.moboverlay.MobOverlayScan;
import codechicken.nei.moboverlay.MobOverlayStyle;
import cpw.mods.fml.relauncher.ReflectionHelper;

public class WorldOverlayRenderer implements IKeyStateTracker {

    public static int chunkOverlayMode = 0;
    public static boolean isMobOverlayOn = false;

    private static final MobOverlayScan MOB_OVERLAY_SCAN = new MobOverlayScan();
    private static final MobOverlayFace MARKED_FACE = new MobOverlayFace();
    private static final MobOverlayDisplayList MOB_OVERLAY_LIST = new MobOverlayDisplayList();
    private static final byte[] COLUMN_SPAWN_MARKS = new byte[2 * MobOverlayScan.MAX_VERTICAL_RADIUS + 1];
    // `readMobOverlayLook()` returns this look while the settings and `minLineY` stay the same, and doesn't allocate a
    // look per frame
    private static MobOverlayLook mobOverlayLook = MobOverlayLook.DEFAULT;

    public static void reset() {
        isMobOverlayOn = false;
        chunkOverlayMode = 0;
    }

    public static void onWorldUnload() {
        MOB_OVERLAY_SCAN.clear();
        MOB_OVERLAY_LIST.delete();
    }

    public static void onChunkLoadOrUnload(Chunk chunk) {
        MOB_OVERLAY_SCAN.onChunkLoadOrUnload(chunk.worldObj, chunk.xPosition, chunk.zPosition);
    }

    @Override
    public void tickKeyStates() {
        if (Minecraft.getMinecraft().currentScreen != null) return;

        if (KeyManager.isPressed("world.moboverlay")) {
            isMobOverlayOn = !isMobOverlayOn;
            NEIClientUtils.printChatMessage(
                    new ChatComponentText(NEIClientUtils.translate("chat.moboverlay." + (isMobOverlayOn ? 1 : 0))));
        }

        if (KeyManager.isPressed("world.chunkoverlay")) {
            chunkOverlayMode = (chunkOverlayMode + 1) % (NEIModContainer.isGT5Loaded() ? 4 : 3);
            // 0-2 (or 3 with gt)
            NEIClientUtils.printChatMessage(
                    new ChatComponentText(NEIClientUtils.translate("chat.chunkoverlay." + chunkOverlayMode)));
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
        if (!isMobOverlayOn) {
            MOB_OVERLAY_SCAN.clear();
            MOB_OVERLAY_LIST.delete();
            return;
        }

        MOB_OVERLAY_SCAN.update(
                entity,
                NEIClientConfig.getIntSetting("world.overlays.mobOverlayRadius"),
                NEIClientConfig.getIntSetting("world.overlays.mobOverlayVerticalRadius"));
        final MobOverlayLook look = readMobOverlayLook(entity, viewEntityY);
        final long worldTicks = entity.worldObj.getTotalWorldTime();
        final double cullDistance = MobOverlayCull.readCullDistance();
        final MobOverlayCull cull = MOB_OVERLAY_LIST.getCompiledCull();
        final boolean isPastCullDistance = cull == null || cull.reachesPastCullDistance(
                viewEntityX,
                viewEntityY,
                viewEntityZ,
                cullDistance,
                MOB_OVERLAY_LIST.getCompiledBox());
        final boolean isShortOfCullDistance = !isPastCullDistance && cull.fallsShortOfCullDistance(cullDistance);
        if (isPastCullDistance
                || MOB_OVERLAY_LIST.isCompileDue(MOB_OVERLAY_SCAN, look, worldTicks, isShortOfCullDistance)) {
            final MobOverlayBox box = MOB_OVERLAY_SCAN.createBox();
            final boolean needsNewCull = cull == null || isShortOfCullDistance
                    || cull.reachesPastCullDistance(viewEntityX, viewEntityY, viewEntityZ, cullDistance, box);
            // Angelica measures the distance to terrain from the view entity's position
            final MobOverlayCull newCull = needsNewCull
                    ? MobOverlayCull.createCullAround(viewEntityX, viewEntityY, viewEntityZ, cullDistance, box)
                    : cull;
            compileMobOverlayList(look, worldTicks, newCull, box, entity.worldObj);
        }

        beginMobOverlayDraw(look.style());
        MOB_OVERLAY_LIST.draw((int) viewEntityX, (int) viewEntityY, (int) viewEntityZ);
    }

    private static MobOverlayLook readMobOverlayLook(Entity entity, double viewEntityY) {
        final MobOverlayStyle style = MobOverlayStyle
                .parseStyle(NEIClientConfig.getSetting("world.overlays.mobOverlayStyle").getValue());
        final int tint = (int) MathHelper
                .clip(NEIClientConfig.getIntSetting("world.overlays.mobOverlayTint"), 0, MobOverlayLook.MAX_TINT);
        final int outlineWidth = (int) MathHelper.clip(
                NEIClientConfig.getIntSetting("world.overlays.mobOverlayOutlineWidth"),
                MobOverlayLook.MIN_OUTLINE_WIDTH,
                MobOverlayLook.MAX_OUTLINE_WIDTH);
        // the camera height of `EntityRenderer.orientCamera()`
        final double PLAYER_Y_OFFSET = 1.62;
        final double eyeY = viewEntityY - (entity.yOffset - PLAYER_Y_OFFSET);
        // the marks of a style without edge lines don't recompile when the eye moves up or down
        final int minLineY = style.hasPass(MobOverlayStyle.Pass.LINES) ? (int) Math.floor(eyeY) + 1 : 0;
        if (!mobOverlayLook.matches(style, tint, outlineWidth, minLineY)) {
            mobOverlayLook = new MobOverlayLook(style, tint, outlineWidth, minLineY);
        }
        return mobOverlayLook;
    }

    private static void compileMobOverlayList(MobOverlayLook look, long worldTicks, MobOverlayCull cull,
            MobOverlayBox box, World world) {
        MOB_OVERLAY_LIST.beginCompile(MOB_OVERLAY_SCAN, box, look, worldTicks, cull);
        for (int chunkX = MOB_OVERLAY_SCAN.getMinChunkX(); chunkX <= MOB_OVERLAY_SCAN.getMaxChunkX(); chunkX++) {
            for (int chunkZ = MOB_OVERLAY_SCAN.getMinChunkZ(); chunkZ <= MOB_OVERLAY_SCAN.getMaxChunkZ(); chunkZ++) {
                final MobOverlayCull.ChunkCullStatus cullStatus = cull
                        .classifyChunkCullStatus(chunkX, chunkZ, box.minY(), box.maxY());
                if (!MOB_OVERLAY_LIST.beginStaleChunk(MOB_OVERLAY_SCAN, chunkX, chunkZ, cullStatus)) continue;

                final boolean hasChunkMarks = MobOverlayCull.isTerrainRendered(world, chunkX, chunkZ)
                        && compileChunkFaces(look, cull, cullStatus, chunkX, chunkZ);
                MOB_OVERLAY_LIST.endChunk(hasChunkMarks);
            }
        }
        MOB_OVERLAY_LIST.endCompile(MOB_OVERLAY_SCAN);
    }

    private static boolean compileChunkFaces(MobOverlayLook look, MobOverlayCull cull,
            MobOverlayCull.ChunkCullStatus cullStatus, int chunkX, int chunkZ) {
        final MobOverlayStyle style = look.style();
        final float alpha = style.computeAlpha(look);
        final Tessellator tessellator = Tessellator.instance;
        final int cornerX = chunkX << MobOverlayScan.CHUNK_SHIFT;
        final int cornerZ = chunkZ << MobOverlayScan.CHUNK_SHIFT;
        final int minX = MOB_OVERLAY_SCAN.getMinX();
        final int minZ = MOB_OVERLAY_SCAN.getMinZ();
        final int minY = MOB_OVERLAY_SCAN.getMinY();
        final int boxWidth = MOB_OVERLAY_SCAN.getBoxWidth();
        final int boxHeight = MOB_OVERLAY_SCAN.getBoxHeight();
        if (cullStatus == MobOverlayCull.ChunkCullStatus.OUTSIDE) return false;

        final int firstBoxX = Math.max(cornerX - minX, 0);
        final int endBoxX = Math.min(cornerX + MobOverlayScan.CHUNK_WIDTH - minX, boxWidth);
        final int firstBoxZ = Math.max(cornerZ - minZ, 0);
        final int endBoxZ = Math.min(cornerZ + MobOverlayScan.CHUNK_WIDTH - minZ, boxWidth);
        final MobOverlayStyle.Pass firstPass = style.passes[0];
        boolean hasMarks = false;
        MARKED_FACE.clearSavedMarks();
        tessellator.startDrawing(firstPass.glPrimitive);
        for (int boxX = firstBoxX; boxX < endBoxX; boxX++) {
            for (int boxZ = firstBoxZ; boxZ < endBoxZ; boxZ++) {
                MOB_OVERLAY_SCAN.copyColumn(boxX, boxZ, COLUMN_SPAWN_MARKS);
                for (int boxY = 0; boxY < boxHeight; boxY++) {
                    final byte spawnMode = MobOverlayScan.extractSpawnMode(COLUMN_SPAWN_MARKS[boxY]);
                    if (spawnMode == MobOverlayScan.NO_SPAWN) continue;
                    if (cullStatus == MobOverlayCull.ChunkCullStatus.CROSSING
                            && !cull.showsCell(minX + boxX, minY + boxY, minZ + boxZ)) {
                        continue;
                    }

                    MARKED_FACE.moveTo(
                            minX + boxX - cornerX,
                            boxY + MobOverlayScan.computeMarkHeight(COLUMN_SPAWN_MARKS[boxY]),
                            minZ + boxZ - cornerZ);
                    if (style.needsNeighborSpawnModes()) {
                        loadNeighborSpawnModes(cull, boxX, boxY, boxZ);
                    } else {
                        MARKED_FACE.setNeighborSpawnMode(0, 0, spawnMode);
                    }
                    MARKED_FACE.applyColor(style.palette, alpha);
                    style.addVertices(MARKED_FACE, firstPass, look);
                    hasMarks = true;
                    // the camera is above the top face of a mark below `minLineY()`, unless the mark is on a partial
                    // block in the block of the eye. When the camera is above a face, the outline under an edge line
                    // would be brighter than the rest of the outline
                    if (minY + boxY >= look.minLineY()) MARKED_FACE.saveMark();
                }
            }
        }
        tessellator.draw();
        final int markCount = MARKED_FACE.getSavedMarkCount();
        for (int passIndex = 1; passIndex < style.passes.length && markCount > 0; passIndex++) {
            final MobOverlayStyle.Pass pass = style.passes[passIndex];
            tessellator.startDrawing(pass.glPrimitive);
            for (int mark = 0; mark < markCount; mark++) {
                MARKED_FACE.loadSavedMark(mark);
                MARKED_FACE.applyColor(style.palette, alpha);
                style.addVertices(MARKED_FACE, pass, look);
            }
            tessellator.draw();
        }
        return hasMarks;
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
        // vanilla leaves the alpha test on, and the test discards a tint with an alpha of 0.1 or less
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glLineWidth(style.computeLineWidth());
        // the outline of `MobOverlayStyle.CONNECTED` lies in the plane of the tint. When depth writes are on, the depth
        // test discards most of the outline
        GL11.glDepthMask(false);
    }

    private static void loadNeighborSpawnModes(MobOverlayCull cull, int boxX, int boxY, int boxZ) {
        final int boxWidth = MOB_OVERLAY_SCAN.getBoxWidth();
        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                final int neighborBoxX = boxX + offsetX;
                final int neighborBoxZ = boxZ + offsetZ;
                final boolean isInScan = neighborBoxX >= 0 && neighborBoxX < boxWidth
                        && neighborBoxZ >= 0
                        && neighborBoxZ < boxWidth;
                // the outline of a cell depends on the spawn mode of each neighbor, so a neighbor past the cull is
                // `OUTSIDE_SCAN`
                final boolean isNeighborShown = isInScan && cull.showsCell(
                        MOB_OVERLAY_SCAN.getMinX() + neighborBoxX,
                        MOB_OVERLAY_SCAN.getMinY() + boxY,
                        MOB_OVERLAY_SCAN.getMinZ() + neighborBoxZ);
                final byte neighborSpawnMode = isNeighborShown
                        ? MOB_OVERLAY_SCAN.readSpawnMode(neighborBoxX, boxY, neighborBoxZ)
                        : MobOverlayFace.OUTSIDE_SCAN;
                MARKED_FACE.setNeighborSpawnMode(offsetX, offsetZ, neighborSpawnMode);
            }
        }
    }

    private static void renderChunkBounds(Entity entity, int intOffsetX, int intOffsetY, int intOffsetZ) {
        if (chunkOverlayMode == 0) return;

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
                if (chunkOverlayMode == 2) {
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
                } else if (chunkOverlayMode == 3) {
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
