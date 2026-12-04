package codechicken.nei.moboverlay;

import java.util.Arrays;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.SpawnerAnimals;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import codechicken.lib.math.MathHelper;

/**
 * {@code MobOverlayScan} has spawn marks of blocks in a box around the player. Each block position of the box is a
 * cell.
 */
public final class MobOverlayScan {

    public static final byte NO_SPAWN = 0;
    public static final byte NIGHT_ONLY = 1;
    public static final byte ANY_TIME = 2;
    public static final int MIN_RADIUS = 8;
    public static final int MAX_RADIUS = 64;
    public static final int DEFAULT_RADIUS = 32;
    public static final int MIN_VERTICAL_RADIUS = 4;
    public static final int MAX_VERTICAL_RADIUS = 64;
    public static final int DEFAULT_VERTICAL_RADIUS = 16;
    public static final int CHUNK_SHIFT = 4;
    public static final int CHUNK_WIDTH = 1 << CHUNK_SHIFT;
    private static final int RECENTRE_DISTANCE = 4;
    private static final int VERTICAL_RECENTRE_DISTANCE = 2;
    private static final int RESCAN_TICKS = 40;
    private static final int SPAWN_MODE_MASK = 3;
    private static final int COVER_TOP_SHIFT = 2;
    private static final int COVER_TOP_STEPS = 32;

    private final IWorldAccess changeListener = new ChangeListener();
    private final Column column = new Column();
    private int radius;
    private int verticalRadius;
    private int width;
    private int height;
    // a ring buffer over the box
    private byte[] spawnMarks = new byte[0];
    private boolean[] isColumnDirty = new boolean[0];
    private boolean hasDirtyColumns;
    private int minX;
    private int minY;
    private int minZ;
    private int nextRescanColumn;
    private int version;
    private int chunkLoadVersion;
    private int widthInChunks;
    private int[] chunkVersions = new int[0];
    private int lastChunkVersion;
    private boolean isBoxScanned;
    private long scannedTicks;
    private World scannedWorld;

    public void clear() {
        final boolean isCleared = scannedWorld == null && width == 0;
        if (isCleared) return;

        if (scannedWorld != null) scannedWorld.removeWorldAccess(changeListener);
        radius = 0;
        verticalRadius = 0;
        width = 0;
        height = 0;
        spawnMarks = new byte[0];
        isColumnDirty = new boolean[0];
        widthInChunks = 0;
        chunkVersions = new int[0];
        isBoxScanned = false;
        scannedWorld = null;
        // a world isn't garbage-collected while `column.chunk` references a chunk of the world
        column.chunk = null;
    }

    public void update(Entity entity, int newRadius, int newVerticalRadius) {
        final World world = entity.worldObj;
        final int clampedRadius = (int) MathHelper.clip(newRadius, MIN_RADIUS, MAX_RADIUS);
        final int clampedVerticalRadius = (int) MathHelper
                .clip(newVerticalRadius, MIN_VERTICAL_RADIUS, MAX_VERTICAL_RADIUS);
        if (radius != clampedRadius || verticalRadius != clampedVerticalRadius) {
            resize(clampedRadius, clampedVerticalRadius);
        }
        final int centreX = MathHelper.floor_double(entity.posX);
        final int centreY = (int) MathHelper.clip(entity.posY, verticalRadius, world.getHeight() - verticalRadius);
        final int centreZ = MathHelper.floor_double(entity.posZ);
        final boolean overlapsScannedBox = Math.abs(centreX - radius - minX) < width
                && Math.abs(centreZ - radius - minZ) < width
                && Math.abs(centreY - verticalRadius - minY) < height;
        final boolean needsFullScan = !isBoxScanned || world != scannedWorld || !overlapsScannedBox;
        if (needsFullScan) {
            if (world != scannedWorld) watchWorld(world);
            scanFullBox(centreX, centreY, centreZ);
            return;
        }

        final long worldTicks = world.getTotalWorldTime();
        if (worldTicks == scannedTicks) return;

        scannedTicks = worldTicks;
        boolean isChanged = moveBox(centreX, centreY, centreZ);
        if (hasDirtyColumns) isChanged |= rescanDirtyColumns();
        isChanged |= rescanSlice();
        if (isChanged) version++;
    }

    /**
     * When a chunk loads or unloads on the client, the result of {@link MobOverlayCull#isTerrainRendered} can change
     * for the chunk columns around the chunk.
     */
    public void markChunkLoadChange(World world, int chunkX, int chunkZ) {
        if (world != scannedWorld) return;

        final int fromChunkX = Math.max(chunkX - 1, getMinChunkX());
        final int toChunkX = Math.min(chunkX + 1, getMaxChunkX());
        final int fromChunkZ = Math.max(chunkZ - 1, getMinChunkZ());
        final int toChunkZ = Math.min(chunkZ + 1, getMaxChunkZ());
        final boolean touchesBox = fromChunkX <= toChunkX && fromChunkZ <= toChunkZ;
        if (!touchesBox) return;

        for (int markedChunkX = fromChunkX; markedChunkX <= toChunkX; markedChunkX++) {
            for (int markedChunkZ = fromChunkZ; markedChunkZ <= toChunkZ; markedChunkZ++) {
                markChunk(markedChunkX, markedChunkZ);
            }
        }
        chunkLoadVersion++;
    }

    public int getVersion() {
        return version;
    }

    public int getChunkLoadVersion() {
        return chunkLoadVersion;
    }

    public int getWidthInChunks() {
        return widthInChunks;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getMinX() {
        return minX;
    }

    public int getMinY() {
        return minY;
    }

    public int getMinZ() {
        return minZ;
    }

    public int getMinChunkX() {
        return minX >> CHUNK_SHIFT;
    }

    public int getMaxChunkX() {
        return (minX + width - 1) >> CHUNK_SHIFT;
    }

    public int getMinChunkZ() {
        return minZ >> CHUNK_SHIFT;
    }

    public int getMaxChunkZ() {
        return (minZ + width - 1) >> CHUNK_SHIFT;
    }

    public MobOverlayBox createBox() {
        return new MobOverlayBox(minX, minY, minZ, minX + width, minY + height, minZ + width);
    }

    public int readChunkVersion(int chunkX, int chunkZ) {
        return chunkVersions[indexChunk(chunkX, chunkZ)];
    }

    public byte readSpawnMode(int boxX, int boxY, int boxZ) {
        return extractSpawnMode(spawnMarks[indexCell(minX + boxX, minY + boxY, minZ + boxZ)]);
    }

    public void readColumn(int boxX, int boxZ, byte[] columnSpawnMarks) {
        final int columnStart = indexColumn(minX + boxX, minZ + boxZ) * height;
        final int bottomCell = Math.floorMod(minY, height);
        System.arraycopy(spawnMarks, columnStart + bottomCell, columnSpawnMarks, 0, height - bottomCell);
        System.arraycopy(spawnMarks, columnStart, columnSpawnMarks, height - bottomCell, bottomCell);
    }

    public static byte extractSpawnMode(byte spawnMark) {
        return (byte) (spawnMark & SPAWN_MODE_MASK);
    }

    public static double computeOverlayYOffset(byte spawnMark) {
        final double OVERLAY_GAP = 0.02;
        return (double) (spawnMark >> COVER_TOP_SHIFT) / COVER_TOP_STEPS + OVERLAY_GAP;
    }

    private void resize(int newRadius, int newVerticalRadius) {
        radius = newRadius;
        verticalRadius = newVerticalRadius;
        width = 2 * newRadius + 1;
        height = 2 * newVerticalRadius + 1;
        spawnMarks = new byte[width * width * height];
        isColumnDirty = new boolean[width * width];
        widthInChunks = ((width - 1) >> CHUNK_SHIFT) + 2;
        chunkVersions = new int[widthInChunks * widthInChunks];
        isBoxScanned = false;
        nextRescanColumn = 0;
    }

    private void scanFullBox(int centreX, int centreY, int centreZ) {
        minX = centreX - radius;
        minY = centreY - verticalRadius;
        minZ = centreZ - radius;
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + width; z++) {
                scanColumn(x, z);
            }
        }
        markAllChunks();
        isBoxScanned = true;
        version++;
        scannedTicks = scannedWorld.getTotalWorldTime();
    }

    private void watchWorld(World world) {
        if (scannedWorld != null) scannedWorld.removeWorldAccess(changeListener);
        world.addWorldAccess(changeListener);
        scannedWorld = world;
    }

    /** @return whether the box moved */
    private boolean moveBox(int centreX, int centreY, int centreZ) {
        boolean isMoved = false;
        final int offsetX = centreX - radius - minX;
        if (Math.abs(offsetX) > RECENTRE_DISTANCE) {
            final int enteringX = offsetX > 0 ? minX + width : minX + offsetX;
            markMovedEdgeChunks(minX, offsetX, Axis.X);
            minX += offsetX;
            for (int x = enteringX; x < enteringX + Math.abs(offsetX); x++) {
                for (int z = minZ; z < minZ + width; z++) {
                    scanColumn(x, z);
                }
            }
            isMoved = true;
        }

        final int offsetZ = centreZ - radius - minZ;
        if (Math.abs(offsetZ) > RECENTRE_DISTANCE) {
            final int enteringZ = offsetZ > 0 ? minZ + width : minZ + offsetZ;
            markMovedEdgeChunks(minZ, offsetZ, Axis.Z);
            minZ += offsetZ;
            for (int x = minX; x < minX + width; x++) {
                for (int z = enteringZ; z < enteringZ + Math.abs(offsetZ); z++) {
                    scanColumn(x, z);
                }
            }
            isMoved = true;
        }

        final int offsetY = centreY - verticalRadius - minY;
        if (Math.abs(offsetY) > VERTICAL_RECENTRE_DISTANCE) {
            final int enteringY = offsetY > 0 ? minY + height : minY + offsetY;
            minY += offsetY;
            for (int x = minX; x < minX + width; x++) {
                for (int z = minZ; z < minZ + width; z++) {
                    column.moveTo(x, z);
                    column.scan(enteringY, enteringY + Math.abs(offsetY));
                }
            }
            markAllChunks();
            isMoved = true;
        }
        return isMoved;
    }

    private boolean rescanDirtyColumns() {
        hasDirtyColumns = false;
        boolean isChanged = false;
        for (int x = minX; x < minX + width; x++) {
            for (int z = minZ; z < minZ + width; z++) {
                if (isColumnDirty[indexColumn(x, z)]) isChanged |= rescanColumn(x, z);
            }
        }
        return isChanged;
    }

    private boolean rescanSlice() {
        final int columnCount = width * width;
        final int sliceEnd = Math.min(columnCount, nextRescanColumn + (columnCount + RESCAN_TICKS - 1) / RESCAN_TICKS);
        boolean isChanged = false;
        for (; nextRescanColumn < sliceEnd; nextRescanColumn++) {
            final int x = minX + nextRescanColumn / width;
            final int z = minZ + nextRescanColumn % width;
            isChanged |= rescanColumn(x, z);
        }
        if (nextRescanColumn >= columnCount) nextRescanColumn = 0;
        return isChanged;
    }

    private boolean scanColumn(int x, int z) {
        column.moveTo(x, z);
        isColumnDirty[indexColumn(x, z)] = false;
        return column.scan(minY, minY + height);
    }

    private boolean rescanColumn(int x, int z) {
        final boolean isChanged = scanColumn(x, z);
        // the connected outline of a cell depends on the spawn modes of the cells beside the cell
        if (isChanged) {
            for (int chunkX = (x - 1) >> CHUNK_SHIFT; chunkX <= (x + 1) >> CHUNK_SHIFT; chunkX++) {
                for (int chunkZ = (z - 1) >> CHUNK_SHIFT; chunkZ <= (z + 1) >> CHUNK_SHIFT; chunkZ++) {
                    markChunk(chunkX, chunkZ);
                }
            }
        }
        return isChanged;
    }

    private void markMovedEdgeChunks(int oldMin, int offset, Axis moveAxis) {
        final int lowFrom = Math.min(oldMin, oldMin + offset);
        final int lowTo = Math.max(oldMin, oldMin + offset);
        markStripChunks(lowFrom, lowTo, moveAxis);
        markStripChunks(lowFrom + width - 1, lowTo + width - 1, moveAxis);
    }

    private void markStripChunks(int from, int to, Axis moveAxis) {
        final int acrossMin = switch (moveAxis) {
            case X -> minZ;
            case Z -> minX;
        };
        final int minAcrossChunk = acrossMin >> CHUNK_SHIFT;
        final int maxAcrossChunk = (acrossMin + width - 1) >> CHUNK_SHIFT;
        for (int alongChunk = from >> CHUNK_SHIFT; alongChunk <= to >> CHUNK_SHIFT; alongChunk++) {
            for (int acrossChunk = minAcrossChunk; acrossChunk <= maxAcrossChunk; acrossChunk++) {
                final int chunkX = switch (moveAxis) {
                    case X -> alongChunk;
                    case Z -> acrossChunk;
                };
                final int chunkZ = switch (moveAxis) {
                    case X -> acrossChunk;
                    case Z -> alongChunk;
                };
                markChunk(chunkX, chunkZ);
            }
        }
    }

    private void markAllChunks() {
        Arrays.fill(chunkVersions, ++lastChunkVersion);
    }

    private void markChunk(int chunkX, int chunkZ) {
        chunkVersions[indexChunk(chunkX, chunkZ)] = ++lastChunkVersion;
    }

    public int indexChunk(int chunkX, int chunkZ) {
        return Math.floorMod(chunkX, widthInChunks) * widthInChunks + Math.floorMod(chunkZ, widthInChunks);
    }

    private int indexColumn(int x, int z) {
        return Math.floorMod(x, width) * width + Math.floorMod(z, width);
    }

    private int indexCell(int x, int y, int z) {
        return indexColumn(x, z) * height + Math.floorMod(y, height);
    }

    private final class Column {

        private final Entity dummyEntity = new EntityPig(null);
        private final AxisAlignedBB spawnBox = AxisAlignedBB.getBoundingBox(0, 0, 0, 0, 0, 0);
        private int x;
        private int z;
        private int localX;
        private int localZ;
        private Chunk chunk;
        private int topY;
        private boolean canBiomeSpawn;

        private void moveTo(int newX, int newZ) {
            x = newX;
            z = newZ;
            localX = x & (CHUNK_WIDTH - 1);
            localZ = z & (CHUNK_WIDTH - 1);
            final BiomeGenBase biome = scannedWorld.getBiomeGenForCoords(x, z);
            canBiomeSpawn = !biome.getSpawnableList(EnumCreatureType.monster).isEmpty()
                    && biome.getSpawningChance() > 0;
            chunk = scannedWorld.getChunkFromBlockCoords(x, z);
            // `Chunk.getHeightValue()` would skip a block with a light opacity of 0. Such blocks include Tinkers'
            // Construct slime grass, a hopper, and a full snow block, and a mob can spawn on each of these blocks.
            final int SECTION_HEIGHT = 16;
            int y = Math.min(minY + height - 1, chunk.getTopFilledSegment() + SECTION_HEIGHT - 1);
            while (y >= minY && chunk.getBlock(localX, y, localZ).isAir(chunk.worldObj, x, y, z)) y--;
            topY = y + 1;
        }

        /** @return whether a spawn mark changed */
        private boolean scan(int fromY, int toY) {
            boolean isChanged = false;
            for (int y = fromY; y < toY; y++) {
                final byte spawnMode = canBiomeSpawn && y <= topY ? getSpawnMode(y) : NO_SPAWN;
                final byte spawnMark = spawnMode == NO_SPAWN ? NO_SPAWN : createSpawnMark(spawnMode, readCoverTop(y));
                final int cell = indexCell(x, y, z);
                isChanged |= spawnMarks[cell] != spawnMark;
                spawnMarks[cell] = spawnMark;
            }
            return isChanged;
        }

        private byte createSpawnMark(byte spawnMode, int coverTop) {
            return (byte) (spawnMode | (coverTop << COVER_TOP_SHIFT));
        }

        private byte getSpawnMode(int y) {
            final int MIN_SAFE_LIGHT = 8;
            if (y >= chunk.worldObj.getHeight()) {
                return NO_SPAWN;
            }

            // Vanilla `SpawnerAnimals.canCreatureTypeSpawnAtLocation()` rejects a normal cube in the cell (such as the
            // inside of a stone block).
            if (chunk.getBlock(localX, y, localZ).isNormalCube()) return NO_SPAWN;

            if (chunk.getSavedLightValue(EnumSkyBlock.Block, localX, y, localZ) >= MIN_SAFE_LIGHT || !SpawnerAnimals
                    .canCreatureTypeSpawnAtLocation(EnumCreatureType.monster, chunk.worldObj, x, y, z)) {
                return NO_SPAWN;
            }

            // the size of a zombie, a creeper and a skeleton that is not a wither skeleton. A taller or wider monster,
            // such as an enderman or a spider, needs more room
            final double MOB_WIDTH = 0.6;
            final double MOB_HEIGHT = 1.8;
            spawnBox.minX = x + 0.5 - MOB_WIDTH / 2;
            spawnBox.maxX = x + 0.5 + MOB_WIDTH / 2;
            spawnBox.minY = y;
            spawnBox.maxY = y + MOB_HEIGHT;
            spawnBox.minZ = z + 0.5 - MOB_WIDTH / 2;
            spawnBox.maxZ = z + 0.5 + MOB_WIDTH / 2;
            if (!chunk.worldObj.getCollidingBoundingBoxes(dummyEntity, spawnBox).isEmpty()
                    || chunk.worldObj.isAnyLiquid(spawnBox)) {
                return NO_SPAWN;
            }

            return chunk.getSavedLightValue(EnumSkyBlock.Sky, localX, y, localZ) >= MIN_SAFE_LIGHT ? NIGHT_ONLY
                    : ANY_TIME;
        }

        private int readCoverTop(int y) {
            final double MAX_COVER_TOP = 0.25;
            final Block block = chunk.getBlock(localX, y, localZ);
            block.setBlockBoundsBasedOnState(chunk.worldObj, x, y, z);
            final double top = block.getBlockBoundsMaxY();
            // A mark on the bounds of a plant or a sloped rail would float above most of the block, so `readCoverTop()`
            // returns 0 for a block taller than `MAX_COVER_TOP`.
            return top > MAX_COVER_TOP ? 0 : (int) Math.ceil(top * COVER_TOP_STEPS);
        }
    }

    private final class ChangeListener implements IWorldAccess {

        @Override
        public void markBlockForUpdate(int x, int y, int z) {
            markChanged(x, y, z);
        }

        @Override
        public void markBlockForRenderUpdate(int x, int y, int z) {
            markChanged(x, y, z);
        }

        @Override
        public void markBlockRangeForRenderUpdate(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
            for (int x = Math.max(fromX, minX); x <= Math.min(toX, minX + width - 1); x++) {
                for (int z = Math.max(fromZ, minZ); z <= Math.min(toZ, minZ + width - 1); z++) {
                    markColumn(x, z);
                }
            }
        }

        @Override
        public void playSound(String soundName, double x, double y, double z, float volume, float pitch) {}

        @Override
        public void playSoundToNearExcept(EntityPlayer player, String soundName, double x, double y, double z,
                float volume, float pitch) {}

        @Override
        public void spawnParticle(String particleName, double x, double y, double z, double velocityX, double velocityY,
                double velocityZ) {}

        @Override
        public void onEntityCreate(Entity entity) {}

        @Override
        public void onEntityDestroy(Entity entity) {}

        @Override
        public void playRecord(String recordName, int x, int y, int z) {}

        @Override
        public void broadcastSound(int soundId, int x, int y, int z, int data) {}

        @Override
        public void playAuxSFX(EntityPlayer player, int sfxType, int x, int y, int z, int data) {}

        @Override
        public void destroyBlockPartially(int breakerId, int x, int y, int z, int progress) {}

        @Override
        public void onStaticEntitiesChanged() {}

        private void markChanged(int x, int y, int z) {
            // spawn modes depend on the block below and the block above
            final boolean isInBox = x >= minX && x < minX + width && z >= minZ && z < minZ + width;
            if (isInBox && y >= minY - 1 && y <= minY + height) markColumn(x, z);
        }

        private void markColumn(int x, int z) {
            isColumnDirty[indexColumn(x, z)] = true;
            hasDirtyColumns = true;
        }
    }

    private enum Axis {
        X,
        Z
    }
}
