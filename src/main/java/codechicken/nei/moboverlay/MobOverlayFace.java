package codechicken.nei.moboverlay;

import net.minecraft.client.renderer.Tessellator;

/** {@code MobOverlayFace} adds the vertices of the mark on one block's top face to {@link Tessellator#instance}. */
public final class MobOverlayFace {

    public static final byte OUTSIDE_SCAN = -2;

    private static final int NEIGHBOURHOOD_SIZE = 3;

    private final byte[] neighbourModes = new byte[NEIGHBOURHOOD_SIZE * NEIGHBOURHOOD_SIZE];
    private double x;
    private double y;
    private double z;

    /** {@code (x, y, z)} is the north-west corner of the block's top face. */
    public void moveTo(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void setNeighbourMode(int offsetX, int offsetZ, byte spawnMode) {
        neighbourModes[indexNeighbour(offsetX, offsetZ)] = spawnMode;
    }

    public void applyColor(MobOverlayStyle.Colouring colouring, float alpha) {
        final boolean isNightOnly = neighbourModes[indexNeighbour(0, 0)] == MobOverlayScan.NIGHT_ONLY;
        final int rgb = switch (colouring) {
            case OVERLAY -> isNightOnly ? 0xFFFF00 : 0xFF0000;
            case STICKER -> isNightOnly ? 0xFFFFFF : 0xFF7373;
        };
        Tessellator.instance.setColorRGBA_I(rgb, Math.round(alpha * 255));
    }

    public boolean isEdgeOutlined(int offsetX, int offsetZ) {
        final byte neighbourMode = neighbourModes[indexNeighbour(offsetX, offsetZ)];
        // `MobOverlayStyle.CONNECTED` doesn't outline the outside edge of the scan
        return neighbourMode != neighbourModes[indexNeighbour(0, 0)] && neighbourMode != OUTSIDE_SCAN;
    }

    public void addFullFace() {
        addVertex(0, 0);
        addVertex(0, 1);
        addVertex(1, 1);
        addVertex(1, 0);
    }

    /** The texture is upright to a player facing north (-z). */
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

    private static int indexNeighbour(int offsetX, int offsetZ) {
        return (offsetX + 1) * NEIGHBOURHOOD_SIZE + offsetZ + 1;
    }
}
