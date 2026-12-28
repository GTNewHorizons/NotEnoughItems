package codechicken.nei.moboverlay;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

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
import net.minecraft.world.WorldProvider;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import codechicken.lib.math.MathHelper;
import codechicken.nei.api.IMonsterSpawnRule;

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
    private static final int RECENTER_DISTANCE = 4;
    private static final int VERTICAL_RECENTER_DISTANCE = 2;
    private static final int ENTITY_RESCAN_TICKS = 40;
    private static final int SPAWN_MODE_MASK = 3;
    private static final int PARTIAL_BLOCK_HEIGHT_SHIFT = 2;
    private static final int PARTIAL_BLOCK_HEIGHT_STEPS = 32;

    private static final Map<Class<? extends WorldProvider>, IMonsterSpawnRule> MONSTER_SPAWN_RULES = new HashMap<>();

    private final IWorldAccess changeListener = new ChangeListener();
    private final Column column = new Column();
    private int radius;
    private int verticalRadius;
    private int boxWidth;
    private int boxHeight;
    // ring buffers over the box
    private byte[] spawnMarks = new byte[0];
    private boolean[] isColumnDirty = new boolean[0];
    private boolean hasDirtyColumns;
    private int minX;
    private int minY;
    private int minZ;
    private int nextRescanColumn;
    private int version;
    private int chunkLoadVersion;
    private int boxWidthInChunks;
    private int[] chunkVersions = new int[0];
    private int lastChunkVersion;
    private boolean isBoxScanned;
    private long scannedTicks;
    private World scannedWorld;
    private boolean isSunFixed;
    private int skylightSubtracted;
    private IMonsterSpawnRule monsterSpawnRule;

    public static void registerMonsterSpawnRule(Class<? extends WorldProvider> providerClass, IMonsterSpawnRule rule) {
        MONSTER_SPAWN_RULES.put(providerClass, rule);
    }

    public void clear() {
        final boolean isCleared = scannedWorld == null && boxWidth == 0;
        if (isCleared) return;

        if (scannedWorld != null) scannedWorld.removeWorldAccess(changeListener);
        radius = 0;
        verticalRadius = 0;
        boxWidth = 0;
        boxHeight = 0;
        spawnMarks = new byte[0];
        isColumnDirty = new boolean[0];
        boxWidthInChunks = 0;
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
        final int centerX = MathHelper.floor_double(entity.posX);
        final int centerY = (int) MathHelper.clip(entity.posY, verticalRadius, world.getHeight() - verticalRadius);
        final int centerZ = MathHelper.floor_double(entity.posZ);
        final boolean overlapsScannedBox = Math.abs(centerX - radius - minX) < boxWidth
                && Math.abs(centerZ - radius - minZ) < boxWidth
                && Math.abs(centerY - verticalRadius - minY) < boxHeight;
        this.isSunFixed = isSunFixed(world.provider);
        this.skylightSubtracted = world.calculateSkylightSubtracted(1.0F);
        this.monsterSpawnRule = MONSTER_SPAWN_RULES.get(world.provider.getClass());
        final boolean needsFullScan = !isBoxScanned || world != scannedWorld || !overlapsScannedBox;
        if (needsFullScan) {
            if (world != scannedWorld) watchWorld(world);
            scanFullBox(centerX, centerY, centerZ);
            return;
        }

        final long worldTicks = world.getTotalWorldTime();
        if (worldTicks == scannedTicks) return;

        scannedTicks = worldTicks;
        boolean isChanged = moveBox(centerX, centerY, centerZ);
        if (hasDirtyColumns) isChanged |= rescanDirtyColumns();
        isChanged |= rescanSlice();
        if (isChanged) version++;
    }

    /**
     * When a chunk loads or unloads on the client, the result of {@link MobOverlayCull#isTerrainRendered} can change
     * for the chunk columns around the chunk.
     */
    public void onChunkLoadOrUnload(World world, int chunkX, int chunkZ) {
        if (world != scannedWorld) return;

        final int fromChunkX = Math.max(chunkX - 1, getMinChunkX());
        final int toChunkX = Math.min(chunkX + 1, getMaxChunkX());
        final int fromChunkZ = Math.max(chunkZ - 1, getMinChunkZ());
        final int toChunkZ = Math.min(chunkZ + 1, getMaxChunkZ());
        final boolean touchesBox = fromChunkX <= toChunkX && fromChunkZ <= toChunkZ;
        if (!touchesBox) return;

        for (int nearChunkX = fromChunkX; nearChunkX <= toChunkX; nearChunkX++) {
            for (int nearChunkZ = fromChunkZ; nearChunkZ <= toChunkZ; nearChunkZ++) {
                incrementChunkVersion(nearChunkX, nearChunkZ);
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

    public int getBoxWidthInChunks() {
        return boxWidthInChunks;
    }

    public int getBoxWidth() {
        return boxWidth;
    }

    public int getBoxHeight() {
        return boxHeight;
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
        return (minX + boxWidth - 1) >> CHUNK_SHIFT;
    }

    public int getMinChunkZ() {
        return minZ >> CHUNK_SHIFT;
    }

    public int getMaxChunkZ() {
        return (minZ + boxWidth - 1) >> CHUNK_SHIFT;
    }

    public MobOverlayBox createBox() {
        return new MobOverlayBox(minX, minY, minZ, minX + boxWidth, minY + boxHeight, minZ + boxWidth);
    }

    public int readChunkVersion(int chunkX, int chunkZ) {
        return chunkVersions[indexChunk(chunkX, chunkZ)];
    }

    public byte readSpawnMode(int boxX, int boxY, int boxZ) {
        return extractSpawnMode(spawnMarks[indexCell(minX + boxX, minY + boxY, minZ + boxZ)]);
    }

    public void copyColumn(int boxX, int boxZ, byte[] columnSpawnMarks) {
        final int columnStart = indexColumn(minX + boxX, minZ + boxZ) * boxHeight;
        final int bottomCell = Math.floorMod(minY, boxHeight);
        System.arraycopy(spawnMarks, columnStart + bottomCell, columnSpawnMarks, 0, boxHeight - bottomCell);
        System.arraycopy(spawnMarks, columnStart, columnSpawnMarks, boxHeight - bottomCell, bottomCell);
    }

    public static byte extractSpawnMode(byte spawnMark) {
        return (byte) (spawnMark & SPAWN_MODE_MASK);
    }

    public static double computeMarkHeight(byte spawnMark) {
        final double MARK_GAP = 0.02;
        return (double) (spawnMark >> PARTIAL_BLOCK_HEIGHT_SHIFT) / PARTIAL_BLOCK_HEIGHT_STEPS + MARK_GAP;
    }

    private void resize(int newRadius, int newVerticalRadius) {
        radius = newRadius;
        verticalRadius = newVerticalRadius;
        boxWidth = 2 * newRadius + 1;
        boxHeight = 2 * newVerticalRadius + 1;
        spawnMarks = new byte[boxWidth * boxWidth * boxHeight];
        isColumnDirty = new boolean[boxWidth * boxWidth];
        boxWidthInChunks = ((boxWidth - 1) >> CHUNK_SHIFT) + 2;
        chunkVersions = new int[boxWidthInChunks * boxWidthInChunks];
        isBoxScanned = false;
        nextRescanColumn = 0;
    }

    private void scanFullBox(int centerX, int centerY, int centerZ) {
        minX = centerX - radius;
        minY = centerY - verticalRadius;
        minZ = centerZ - radius;
        for (int x = minX; x < minX + boxWidth; x++) {
            for (int z = minZ; z < minZ + boxWidth; z++) {
                scanColumn(x, z);
            }
        }
        incrementAllChunkVersions();
        isBoxScanned = true;
        version++;
        scannedTicks = scannedWorld.getTotalWorldTime();
    }

    private static boolean isSunFixed(WorldProvider provider) {
        // Galacticraft ignores the time argument and reads the time from the world, so the partial ticks change too.
        // 5000 and 12001 are coprime, so the angles can't all match because of the length of a day
        final float angle = provider.calculateCelestialAngle(0, 0);
        return angle == provider.calculateCelestialAngle(5000, 5000)
                && angle == provider.calculateCelestialAngle(12001, 12001);
    }

    private void watchWorld(World world) {
        if (scannedWorld != null) scannedWorld.removeWorldAccess(changeListener);
        world.addWorldAccess(changeListener);
        scannedWorld = world;
    }

    /** @return whether the box moved */
    private boolean moveBox(int centerX, int centerY, int centerZ) {
        boolean isMoved = false;
        final int offsetX = centerX - radius - minX;
        if (Math.abs(offsetX) > RECENTER_DISTANCE) {
            final int enteringX = offsetX > 0 ? minX + boxWidth : minX + offsetX;
            markMovedEdgeChunks(minX, offsetX, Axis.X);
            minX += offsetX;
            for (int x = enteringX; x < enteringX + Math.abs(offsetX); x++) {
                for (int z = minZ; z < minZ + boxWidth; z++) {
                    scanColumn(x, z);
                }
            }
            isMoved = true;
        }

        final int offsetZ = centerZ - radius - minZ;
        if (Math.abs(offsetZ) > RECENTER_DISTANCE) {
            final int enteringZ = offsetZ > 0 ? minZ + boxWidth : minZ + offsetZ;
            markMovedEdgeChunks(minZ, offsetZ, Axis.Z);
            minZ += offsetZ;
            for (int x = minX; x < minX + boxWidth; x++) {
                for (int z = enteringZ; z < enteringZ + Math.abs(offsetZ); z++) {
                    scanColumn(x, z);
                }
            }
            isMoved = true;
        }

        final int offsetY = centerY - verticalRadius - minY;
        if (Math.abs(offsetY) > VERTICAL_RECENTER_DISTANCE) {
            final int enteringY = offsetY > 0 ? minY + boxHeight : minY + offsetY;
            minY += offsetY;
            for (int x = minX; x < minX + boxWidth; x++) {
                for (int z = minZ; z < minZ + boxWidth; z++) {
                    column.moveTo(x, z);
                    column.scan(enteringY, enteringY + Math.abs(offsetY));
                }
            }
            incrementAllChunkVersions();
            isMoved = true;
        }
        return isMoved;
    }

    private boolean rescanDirtyColumns() {
        hasDirtyColumns = false;
        boolean isChanged = false;
        for (int x = minX; x < minX + boxWidth; x++) {
            for (int z = minZ; z < minZ + boxWidth; z++) {
                if (isColumnDirty[indexColumn(x, z)]) isChanged |= rescanColumn(x, z);
            }
        }
        return isChanged;
    }

    private boolean rescanSlice() {
        final int columnCount = boxWidth * boxWidth;
        final int sliceEnd = Math
                .min(columnCount, nextRescanColumn + (columnCount + ENTITY_RESCAN_TICKS - 1) / ENTITY_RESCAN_TICKS);
        boolean isChanged = false;
        while (nextRescanColumn < sliceEnd) {
            final int x = minX + nextRescanColumn / boxWidth;
            final int z = minZ + nextRescanColumn % boxWidth;
            isChanged |= rescanColumn(x, z);
            nextRescanColumn++;
        }
        if (nextRescanColumn >= columnCount) nextRescanColumn = 0;
        return isChanged;
    }

    private boolean scanColumn(int x, int z) {
        column.moveTo(x, z);
        isColumnDirty[indexColumn(x, z)] = false;
        return column.scan(minY, minY + boxHeight);
    }

    private boolean rescanColumn(int x, int z) {
        final boolean isChanged = scanColumn(x, z);
        // the connected outline of a cell depends on the spawn modes of the cells beside the cell
        if (isChanged) {
            for (int chunkX = (x - 1) >> CHUNK_SHIFT; chunkX <= (x + 1) >> CHUNK_SHIFT; chunkX++) {
                for (int chunkZ = (z - 1) >> CHUNK_SHIFT; chunkZ <= (z + 1) >> CHUNK_SHIFT; chunkZ++) {
                    incrementChunkVersion(chunkX, chunkZ);
                }
            }
        }
        return isChanged;
    }

    private void markMovedEdgeChunks(int oldMin, int offset, Axis moveAxis) {
        final int lowFrom = Math.min(oldMin, oldMin + offset);
        final int lowTo = Math.max(oldMin, oldMin + offset);
        markStripOfChunks(lowFrom, lowTo, moveAxis);
        markStripOfChunks(lowFrom + boxWidth - 1, lowTo + boxWidth - 1, moveAxis);
    }

    private void markStripOfChunks(int from, int to, Axis moveAxis) {
        final int acrossMin = switch (moveAxis) {
            case X -> minZ;
            case Z -> minX;
        };
        final int minAcrossChunk = acrossMin >> CHUNK_SHIFT;
        final int maxAcrossChunk = (acrossMin + boxWidth - 1) >> CHUNK_SHIFT;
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
                incrementChunkVersion(chunkX, chunkZ);
            }
        }
    }

    private void incrementAllChunkVersions() {
        Arrays.fill(chunkVersions, ++lastChunkVersion);
    }

    private void incrementChunkVersion(int chunkX, int chunkZ) {
        chunkVersions[indexChunk(chunkX, chunkZ)] = ++lastChunkVersion;
    }

    public int indexChunk(int chunkX, int chunkZ) {
        return Math.floorMod(chunkX, boxWidthInChunks) * boxWidthInChunks + Math.floorMod(chunkZ, boxWidthInChunks);
    }

    private int indexColumn(int x, int z) {
        return Math.floorMod(x, boxWidth) * boxWidth + Math.floorMod(z, boxWidth);
    }

    private int indexCell(int x, int y, int z) {
        return indexColumn(x, z) * boxHeight + Math.floorMod(y, boxHeight);
    }

    private final class Column {

        private final Entity dummyEntity = new EntityPig(null);
        private final AxisAlignedBB mobBounds = AxisAlignedBB.getBoundingBox(0, 0, 0, 0, 0, 0);
        private int x;
        private int z;
        private int localX;
        private int localZ;
        private Chunk chunk;
        private int maxSpawnY;
        private boolean canBiomeSpawn;
        private BiomeGenBase biome;

        private void moveTo(int newX, int newZ) {
            x = newX;
            z = newZ;
            localX = x & (CHUNK_WIDTH - 1);
            localZ = z & (CHUNK_WIDTH - 1);
            this.biome = scannedWorld.getBiomeGenForCoords(x, z);
            canBiomeSpawn = monsterSpawnRule == null && !biome.getSpawnableList(EnumCreatureType.monster).isEmpty()
                    && biome.getSpawningChance() > 0;
            chunk = scannedWorld.getChunkFromBlockCoords(x, z);
            // `Chunk.getHeightValue()` would skip a block with a light opacity of 0. Such blocks include Tinkers'
            // Construct slime grass, a hopper, and a full snow block, and a mob can spawn on each of these blocks.
            final int SECTION_HEIGHT = 16;
            int y = Math.min(minY + boxHeight - 1, chunk.getTopFilledSegment() + SECTION_HEIGHT - 1);
            while (y >= minY && chunk.getBlock(localX, y, localZ).isAir(chunk.worldObj, x, y, z)) y--;
            maxSpawnY = y + 1;
        }

        /** @return whether a spawn mark changed */
        private boolean scan(int fromY, int toY) {
            boolean isChanged = false;
            for (int y = fromY; y < toY; y++) {
                final byte spawnMode = y <= maxSpawnY && canMonsterSpawn(y) ? computeSpawnMode(y) : NO_SPAWN;
                final byte spawnMark = spawnMode == NO_SPAWN ? NO_SPAWN
                        : createSpawnMark(spawnMode, readPartialBlockHeight(y));
                final int cell = indexCell(x, y, z);
                isChanged |= spawnMarks[cell] != spawnMark;
                spawnMarks[cell] = spawnMark;
            }
            return isChanged;
        }

        private boolean canMonsterSpawn(int y) {
            return monsterSpawnRule == null ? canBiomeSpawn : monsterSpawnRule.canSpawn(this.biome, x, y, z);
        }

        private byte createSpawnMark(byte spawnMode, int partialBlockHeight) {
            return (byte) (spawnMode | (partialBlockHeight << PARTIAL_BLOCK_HEIGHT_SHIFT));
        }

        private byte computeSpawnMode(int y) {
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
            mobBounds.minX = x + 0.5 - MOB_WIDTH / 2;
            mobBounds.maxX = x + 0.5 + MOB_WIDTH / 2;
            mobBounds.minY = y;
            mobBounds.maxY = y + MOB_HEIGHT;
            mobBounds.minZ = z + 0.5 - MOB_WIDTH / 2;
            mobBounds.maxZ = z + 0.5 + MOB_WIDTH / 2;
            if (!chunk.worldObj.getCollidingBoundingBoxes(dummyEntity, mobBounds).isEmpty()
                    || chunk.worldObj.isAnyLiquid(mobBounds)) {
                return NO_SPAWN;
            }

            final int skyLight = chunk.getSavedLightValue(EnumSkyBlock.Sky, localX, y, localZ);
            if (skyLight < MIN_SAFE_LIGHT) return ANY_TIME;
            if (!isSunFixed) return NIGHT_ONLY;
            return skyLight - skylightSubtracted < MIN_SAFE_LIGHT ? ANY_TIME : NO_SPAWN;
        }

        private int readPartialBlockHeight(int y) {
            final double MAX_PARTIAL_BLOCK_HEIGHT = 0.25;
            final Block block = chunk.getBlock(localX, y, localZ);
            block.setBlockBoundsBasedOnState(chunk.worldObj, x, y, z);
            final double blockTop = block.getBlockBoundsMaxY();
            // A mark on the bounds of a plant or a sloped rail would float above most of the block, so
            // `readPartialBlockHeight()` returns 0 for a block taller than `MAX_PARTIAL_BLOCK_HEIGHT`.
            return blockTop > MAX_PARTIAL_BLOCK_HEIGHT ? 0 : (int) Math.ceil(blockTop * PARTIAL_BLOCK_HEIGHT_STEPS);
        }
    }

    private final class ChangeListener implements IWorldAccess {

        @Override
        public void markBlockForUpdate(int x, int y, int z) {
            setColumnDirtyAt(x, y, z);
        }

        @Override
        public void markBlockForRenderUpdate(int x, int y, int z) {
            setColumnDirtyAt(x, y, z);
        }

        @Override
        public void markBlockRangeForRenderUpdate(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
            for (int x = Math.max(fromX, minX); x <= Math.min(toX, minX + boxWidth - 1); x++) {
                for (int z = Math.max(fromZ, minZ); z <= Math.min(toZ, minZ + boxWidth - 1); z++) {
                    setColumnDirty(x, z);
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

        private void setColumnDirtyAt(int x, int y, int z) {
            // spawn modes depend on the block below and the block above
            final boolean isInBox = x >= minX && x < minX + boxWidth && z >= minZ && z < minZ + boxWidth;
            if (isInBox && y >= minY - 1 && y <= minY + boxHeight) setColumnDirty(x, z);
        }

        private void setColumnDirty(int x, int z) {
            isColumnDirty[indexColumn(x, z)] = true;
            hasDirtyColumns = true;
        }
    }

    private enum Axis {
        X,
        Z
    }
}
