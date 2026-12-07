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

    private int firstChunkListId = NO_LIST;
    private int overlayListId = NO_LIST;
    @Nullable
    private MobOverlayBox compiledBox;
    private int boxWidthInChunks;
    private boolean[] isCompiled = new boolean[0];
    private boolean[] hasMarks = new boolean[0];
    private int[] compiledChunkVersions = new int[0];
    private boolean[] isCutByCull = new boolean[0];
    @Nullable
    private MobOverlayCull compiledCull;
    private boolean isCullChanged;
    private int compiledScanVersion;
    private int compiledChunkLoadVersion;
    private MobOverlayStyle compiledStyle;
    private boolean neededLoadedNeighborChunks;
    private long compiledTicks;
    private int compilingChunkIndex;

    @Nullable
    public MobOverlayCull getCompiledCull() {
        return compiledCull;
    }

    @Nullable
    public MobOverlayBox getCompiledBox() {
        return compiledBox;
    }

    public boolean isCompileDue(MobOverlayScan scan, MobOverlayStyle currentStyle, long worldTicks,
            boolean isCullStale) {
        final int MIN_COMPILE_TICKS = 5;
        if (firstChunkListId == NO_LIST || compiledStyle != currentStyle) return true;
        if (compiledChunkLoadVersion != scan.getChunkLoadVersion()) return true;
        if (neededLoadedNeighborChunks != MobOverlayCull.needsLoadedNeighborChunks()) return true;

        final boolean hasCompileIntervalPassed = worldTicks - compiledTicks >= MIN_COMPILE_TICKS
                || worldTicks < compiledTicks;
        return (compiledScanVersion != scan.getVersion() || isCullStale) && hasCompileIntervalPassed;
    }

    public void beginCompile(MobOverlayScan scan, MobOverlayBox box, MobOverlayStyle newStyle, long worldTicks,
            MobOverlayCull newCull) {
        if (boxWidthInChunks != scan.getBoxWidthInChunks()) resize(scan.getBoxWidthInChunks());
        final boolean needsLoadedNeighborChunks = MobOverlayCull.needsLoadedNeighborChunks();
        if (compiledStyle != newStyle || neededLoadedNeighborChunks != needsLoadedNeighborChunks)
            Arrays.fill(isCompiled, false);
        neededLoadedNeighborChunks = needsLoadedNeighborChunks;
        isCullChanged = newCull != compiledCull;
        compiledCull = newCull;
        compiledScanVersion = scan.getVersion();
        compiledChunkLoadVersion = scan.getChunkLoadVersion();
        compiledStyle = newStyle;
        compiledTicks = worldTicks;
        compiledBox = box;
    }

    public boolean beginStaleChunk(MobOverlayScan scan, int chunkX, int chunkZ,
            MobOverlayCull.ChunkCullStatus cullStatus) {
        final int chunk = scan.indexChunk(chunkX, chunkZ);
        final int chunkVersion = scan.readChunkVersion(chunkX, chunkZ);
        final boolean isCut = cullStatus != MobOverlayCull.ChunkCullStatus.INSIDE;
        final boolean isCutChanged = isCullChanged && (isCutByCull[chunk] || isCut);
        if (isCompiled[chunk] && compiledChunkVersions[chunk] == chunkVersion && !isCutChanged) return false;

        isCutByCull[chunk] = isCut;
        isCompiled[chunk] = true;
        compiledChunkVersions[chunk] = chunkVersion;
        compilingChunkIndex = chunk;
        GL11.glNewList(firstChunkListId + chunk, GL11.GL_COMPILE);
        return true;
    }

    public void endChunk(boolean hasChunkMarks) {
        GL11.glEndList();
        hasMarks[compilingChunkIndex] = hasChunkMarks;
    }

    public void endCompile(MobOverlayScan scan) {
        GL11.glNewList(overlayListId, GL11.GL_COMPILE);
        for (int chunkX = scan.getMinChunkX(); chunkX <= scan.getMaxChunkX(); chunkX++) {
            for (int chunkZ = scan.getMinChunkZ(); chunkZ <= scan.getMaxChunkZ(); chunkZ++) {
                final int chunk = scan.indexChunk(chunkX, chunkZ);
                if (!hasMarks[chunk]) continue;

                GL11.glPushMatrix();
                GL11.glTranslated(
                        (chunkX << MobOverlayScan.CHUNK_SHIFT) - compiledBox.minX(),
                        0,
                        (chunkZ << MobOverlayScan.CHUNK_SHIFT) - compiledBox.minZ());
                GL11.glCallList(firstChunkListId + chunk);
                GL11.glPopMatrix();
            }
        }
        GL11.glEndList();
    }

    /** The model view matrix is relative to block ({@code originX}, {@code originY}, {@code originZ}). */
    public void draw(int originX, int originY, int originZ) {
        GL11.glPushMatrix();
        GL11.glTranslated(compiledBox.minX() - originX, compiledBox.minY() - originY, compiledBox.minZ() - originZ);
        GL11.glCallList(overlayListId);
        GL11.glPopMatrix();
    }

    private void resize(int newBoxWidthInChunks) {
        final int chunkCount = newBoxWidthInChunks * newBoxWidthInChunks;
        delete();

        boxWidthInChunks = newBoxWidthInChunks;
        firstChunkListId = GLAllocation.generateDisplayLists(chunkCount + 1);
        overlayListId = firstChunkListId + chunkCount;

        isCompiled = new boolean[chunkCount];
        hasMarks = new boolean[chunkCount];
        compiledChunkVersions = new int[chunkCount];
        isCutByCull = new boolean[chunkCount];
    }

    public void delete() {
        if (firstChunkListId == NO_LIST) return;

        GLAllocation.deleteDisplayLists(firstChunkListId);
        firstChunkListId = NO_LIST;
        overlayListId = NO_LIST;
        boxWidthInChunks = 0;
        Arrays.fill(isCompiled, false);
        compiledCull = null;
    }
}
