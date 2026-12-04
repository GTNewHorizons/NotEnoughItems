package codechicken.nei.moboverlay;

import java.util.Arrays;

import javax.annotation.Nullable;

import net.minecraft.client.renderer.GLAllocation;

import org.lwjgl.opengl.GL11;

/**
 * {@code MobOverlayDisplayList} compiles the overlay quads of each chunk column of a {@link MobOverlayScan} box into
 * one GL display list.
 */
public final class MobOverlayDisplayList {

    private static final int NO_LIST = -1;

    private int firstListId = NO_LIST;
    private int parentListId = NO_LIST;
    @Nullable
    private MobOverlayBox compiledBox;
    private int widthInChunks;
    private boolean[] isCompiled = new boolean[0];
    private boolean[] hasFaces = new boolean[0];
    private int[] compiledChunkVersion = new int[0];
    private boolean[] isCutByCull = new boolean[0];
    @Nullable
    private MobOverlayCull compiledCull;
    private boolean isCullChanged;
    private int compiledScanVersion;
    private int compiledChunkLoadVersion;
    private MobOverlayStyle compiledStyle;
    private long compiledTicks;
    private int compilingChunk;

    @Nullable
    public MobOverlayCull getCompiledCull() {
        return compiledCull;
    }

    @Nullable
    public MobOverlayBox getCompiledBox() {
        return compiledBox;
    }

    public boolean isCompileDue(MobOverlayScan scan, MobOverlayStyle currentStyle, long worldTicks,
            boolean isShortOfTerrain) {
        final int MIN_COMPILE_TICKS = 5;
        if (firstListId == NO_LIST || compiledStyle != currentStyle) return true;
        // a mark over a chunk that Angelica stops rendering would pass the depth test during the wait
        if (compiledChunkLoadVersion != scan.getChunkLoadVersion()) return true;

        // the total world time of the client is the time of the last time packet from the server, so `worldTicks` can
        // be lower than `compiledTicks` without a world change
        final boolean isWaitOver = worldTicks - compiledTicks >= MIN_COMPILE_TICKS || worldTicks < compiledTicks;
        return (compiledScanVersion != scan.getVersion() || isShortOfTerrain) && isWaitOver;
    }

    public void beginCompile(MobOverlayScan scan, MobOverlayBox box, MobOverlayStyle newStyle, long worldTicks,
            MobOverlayCull newCull) {
        if (widthInChunks != scan.getWidthInChunks()) resize(scan.getWidthInChunks());
        if (compiledStyle != newStyle) Arrays.fill(isCompiled, false);
        isCullChanged = newCull != compiledCull;
        compiledCull = newCull;
        compiledScanVersion = scan.getVersion();
        compiledChunkLoadVersion = scan.getChunkLoadVersion();
        compiledStyle = newStyle;
        compiledTicks = worldTicks;
        compiledBox = box;
    }

    public boolean beginStaleChunk(MobOverlayScan scan, int chunkX, int chunkZ, MobOverlayCull.ChunkCover cover) {
        final int chunk = scan.indexChunk(chunkX, chunkZ);
        final int chunkVersion = scan.readChunkVersion(chunkX, chunkZ);
        final boolean isCut = cover != MobOverlayCull.ChunkCover.INSIDE;
        final boolean isCutChanged = isCullChanged && (isCutByCull[chunk] || isCut);
        if (isCompiled[chunk] && compiledChunkVersion[chunk] == chunkVersion && !isCutChanged) return false;

        isCutByCull[chunk] = isCut;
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
                final int chunk = scan.indexChunk(chunkX, chunkZ);
                if (!hasFaces[chunk]) continue;

                GL11.glPushMatrix();
                GL11.glTranslated(
                        (chunkX << MobOverlayScan.CHUNK_SHIFT) - compiledBox.minX(),
                        0,
                        (chunkZ << MobOverlayScan.CHUNK_SHIFT) - compiledBox.minZ());
                GL11.glCallList(firstListId + chunk);
                GL11.glPopMatrix();
            }
        }
        GL11.glEndList();
    }

    /** The model view matrix is relative to block ({@code originX}, {@code originY}, {@code originZ}). */
    public void draw(int originX, int originY, int originZ) {
        GL11.glPushMatrix();
        GL11.glTranslated(compiledBox.minX() - originX, compiledBox.minY() - originY, compiledBox.minZ() - originZ);
        GL11.glCallList(parentListId);
        GL11.glPopMatrix();
    }

    private void resize(int newWidthInChunks) {
        final int chunkCount = newWidthInChunks * newWidthInChunks;
        delete();

        widthInChunks = newWidthInChunks;
        firstListId = GLAllocation.generateDisplayLists(chunkCount + 1);
        parentListId = firstListId + chunkCount;

        isCompiled = new boolean[chunkCount];
        hasFaces = new boolean[chunkCount];
        compiledChunkVersion = new int[chunkCount];
        isCutByCull = new boolean[chunkCount];
    }

    public void delete() {
        if (firstListId == NO_LIST) return;

        GLAllocation.deleteDisplayLists(firstListId);
        firstListId = NO_LIST;
        parentListId = NO_LIST;
        widthInChunks = 0;
        Arrays.fill(isCompiled, false);
        compiledCull = null;
    }
}
