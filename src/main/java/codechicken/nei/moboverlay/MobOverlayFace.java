package codechicken.nei.moboverlay;

import net.minecraft.client.renderer.Tessellator;

/** {@code MobOverlayFace} adds the vertices of the mark on one block's top face to {@link Tessellator#instance}. */
public final class MobOverlayFace {

    public static final byte OUTSIDE_SCAN = -2;

    private static final int NEIGHBORHOOD_SIZE = 3;

    private final byte[] neighborModes = new byte[NEIGHBORHOOD_SIZE * NEIGHBORHOOD_SIZE];
    private double x;
    private double y;
    private double z;

    /** {@code (x, y, z)} is the north-west corner of the block's top face. */
    public void moveTo(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void setNeighborSpawnMode(int offsetX, int offsetZ, byte spawnMode) {
        neighborModes[findNeighborIndex(offsetX, offsetZ)] = spawnMode;
    }

    public void applyColor(MobOverlayStyle.Palette palette, float alpha) {
        final boolean isNightOnly = neighborModes[findNeighborIndex(0, 0)] == MobOverlayScan.NIGHT_ONLY;
        final int rgb = switch (palette) {
            case OVERLAY -> isNightOnly ? 0xFFFF00 : 0xFF0000;
            case STICKER -> isNightOnly ? 0xFFFFFF : 0xFF7373;
        };
        Tessellator.instance.setColorRGBA_I(rgb, Math.round(alpha * 255));
    }

    public boolean isConnected(int offsetX, int offsetZ) {
        final byte neighborMode = neighborModes[findNeighborIndex(offsetX, offsetZ)];
        return neighborMode != neighborModes[findNeighborIndex(0, 0)] && neighborMode != OUTSIDE_SCAN;
    }

    public void addFullFace() {
        addVertex(0, 0);
        addVertex(0, 1);
        addVertex(1, 1);
        addVertex(1, 0);
    }

    public void addTexturedFace() {
        addTexturedVertex(0, 0);
        addTexturedVertex(0, 1);
        addTexturedVertex(1, 1);
        addTexturedVertex(1, 0);
    }

    public void addVertex(double offsetX, double offsetZ) {
        Tessellator.instance.addVertex(x + offsetX, y, z + offsetZ);
    }

    private void addTexturedVertex(double offsetX, double offsetZ) {
        Tessellator.instance.setTextureUV(offsetX, offsetZ);
        addVertex(offsetX, offsetZ);
    }

    private static int findNeighborIndex(int offsetX, int offsetZ) {
        return (offsetX + 1) * NEIGHBORHOOD_SIZE + offsetZ + 1;
    }
}
