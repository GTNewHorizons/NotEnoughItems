package codechicken.nei.moboverlay;

import java.util.Arrays;

import javax.annotation.Nullable;

import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

/**
 * {@code MobOverlayDisplayList} compiles the overlay quads of each chunk column of a {@link MobOverlayScan} box into
 * one GL display list. The list of a chunk column is compiled again after one of these:
 * <ul>
 * <li>a change of the style</li>
 * <li>a new version from {@link MobOverlayScan#readChunkVersion} for the chunk column</li>
 * <li>a new {@link MobOverlayCull} that changes the cells of the chunk column</li>
 * <li>a change of the result of {@link MobOverlayCull#isTerrainRendered} for the chunk column</li>
 * </ul>
 */
public final class MobOverlayDisplayList {

    private static final int NO_LIST = -1;

    private int firstListId = NO_LIST;
    private int parentListId = NO_LIST;
    private int anchorX;
    private int anchorY;
    private int anchorZ;
    private int chunkWidth;
    private boolean[] isCompiled = new boolean[0];
    private boolean[] hasFaces = new boolean[0];
    private int[] compiledChunkVersion = new int[0];
    private boolean[] isCutByCull = new boolean[0];
    private boolean[] wasTerrainRendered = new boolean[0];
    @Nullable
    private MobOverlayCull cull;
    private boolean isCullChanged;
    private int scanVersion;
    private MobOverlayStyle style;
    private long compiledTicks;
    private int compilingChunk;

    @Nullable
    public MobOverlayCull getCull() {
        return cull;
    }

    public boolean isCompileDue(int currentScanVersion, MobOverlayStyle currentStyle, long worldTicks,
            boolean isShortOfTerrain) {
        final int MIN_COMPILE_TICKS = 5;
        if (firstListId == NO_LIST || style != currentStyle) return true;

        // after a dimension change or a server switch, `worldTicks` can be lower than `compiledTicks`
        final boolean isWaitOver = worldTicks - compiledTicks >= MIN_COMPILE_TICKS || worldTicks < compiledTicks;
        return (scanVersion != currentScanVersion || isShortOfTerrain) && isWaitOver;
    }

    public boolean hasRenderedTerrainChanged(MobOverlayScan scan, World world) {
        for (int chunkX = scan.getMinChunkX(); chunkX <= scan.getMaxChunkX(); chunkX++) {
            for (int chunkZ = scan.getMinChunkZ(); chunkZ <= scan.getMaxChunkZ(); chunkZ++) {
                final int chunk = scan.findChunk(chunkX, chunkZ);
                if (isCompiled[chunk]
                        && wasTerrainRendered[chunk] != MobOverlayCull.isTerrainRendered(world, chunkX, chunkZ)) {
                    return true;
                }
            }
        }
        return false;
    }

    public void beginCompile(MobOverlayScan scan, MobOverlayStyle newStyle, long worldTicks, MobOverlayCull newCull) {
        if (chunkWidth != scan.getChunkWidth()) resize(scan.getChunkWidth());
        if (style != newStyle) Arrays.fill(isCompiled, false);
        isCullChanged = newCull != cull;
        cull = newCull;
        scanVersion = scan.getVersion();
        style = newStyle;
        compiledTicks = worldTicks;
        anchorX = scan.getMinX();
        anchorY = scan.getMinY();
        anchorZ = scan.getMinZ();
    }

    public boolean beginStaleChunk(MobOverlayScan scan, int chunkX, int chunkZ, boolean isTerrainRendered) {
        final int chunk = scan.findChunk(chunkX, chunkZ);
        final int chunkVersion = scan.readChunkVersion(chunkX, chunkZ);
        final boolean isCut = cull.classifyChunk(chunkX, chunkZ, scan.getMinY(), scan.getMinY() + scan.getHeight())
                != MobOverlayCull.ChunkCover.INSIDE;
        final boolean isCutChanged = isCullChanged && (isCutByCull[chunk] || isCut);
        if (isCompiled[chunk] && compiledChunkVersion[chunk] == chunkVersion
                && !isCutChanged
                && wasTerrainRendered[chunk] == isTerrainRendered) {
            return false;
        }

        isCutByCull[chunk] = isCut;
        wasTerrainRendered[chunk] = isTerrainRendered;
        isCompiled[chunk] = true;
        compiledChunkVersion[chunk] = chunkVersion;
        compilingChunk = chunk;
        GL11.glNewList(firstListId + chunk, GL11.GL_COMPILE);
        return true;
    }

    public void endChunk(boolean hasChunkFaces) {
        GL11.glEndList();
        hasFaces[compilingChunk] = hasChunkFaces;
    }

    public void endCompile(MobOverlayScan scan) {
        GL11.glNewList(parentListId, GL11.GL_COMPILE);
        for (int chunkX = scan.getMinChunkX(); chunkX <= scan.getMaxChunkX(); chunkX++) {
            for (int chunkZ = scan.getMinChunkZ(); chunkZ <= scan.getMaxChunkZ(); chunkZ++) {
                final int chunk = scan.findChunk(chunkX, chunkZ);
                if (!hasFaces[chunk]) continue;

                GL11.glPushMatrix();
                GL11.glTranslated(
                        (chunkX << MobOverlayScan.CHUNK_SHIFT) - anchorX,
                        0,
                        (chunkZ << MobOverlayScan.CHUNK_SHIFT) - anchorZ);
                GL11.glCallList(firstListId + chunk);
                GL11.glPopMatrix();
            }
        }
        GL11.glEndList();
    }

    /** The model view matrix is relative to block ({@code originX}, {@code originY}, {@code originZ}). */
    public void draw(int originX, int originY, int originZ) {
        GL11.glPushMatrix();
        GL11.glTranslated(anchorX - originX, anchorY - originY, anchorZ - originZ);
        GL11.glCallList(parentListId);
        GL11.glPopMatrix();
    }

    private void resize(int newChunkWidth) {
        final int chunkCount = newChunkWidth * newChunkWidth;
        delete();

        chunkWidth = newChunkWidth;
        firstListId = GLAllocation.generateDisplayLists(chunkCount + 1);
        parentListId = firstListId + chunkCount;

        isCompiled = new boolean[chunkCount];
        hasFaces = new boolean[chunkCount];
        compiledChunkVersion = new int[chunkCount];
        isCutByCull = new boolean[chunkCount];
        wasTerrainRendered = new boolean[chunkCount];
    }

    public void delete() {
        if (firstListId == NO_LIST) return;

        GLAllocation.deleteDisplayLists(firstListId);
        firstListId = NO_LIST;
        parentListId = NO_LIST;
        chunkWidth = 0;
        Arrays.fill(isCompiled, false);
        cull = null;
    }
}
