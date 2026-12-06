package codechicken.nei.moboverlay;

import java.util.StringJoiner;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import codechicken.nei.moboverlay.MobOverlayFace.TextureMapping;

/** A style is the look of the marks on blocks where mobs can spawn. */
public enum MobOverlayStyle {

    /** NEI's original cross from corner to corner. */
    X("x", GL11.GL_LINES) {

        @Override
        public void addVertices(MobOverlayFace face) {
            face.addVertex(0, 0);
            face.addVertex(1, 1);
            face.addVertex(1, 0);
            face.addVertex(0, 1);
        }
    },

    /** A light tint and a stronger connected-texture outline around each area of one spawn mode. */
    CONNECTED("connected", GL11.GL_QUADS) {

        @Override
        public void addVertices(MobOverlayFace face) {
            face.addRectangle(0, 0, 1, 1, TextureMapping.NONE);
            face.applyColor(Palette.OVERLAY, MARK_ALPHA);
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                    // a corner subcell is drawn when either edge next to the corner is outlined or when the corner is
                    // an inside corner
                    final boolean isSubcellOutlined = face.isConnected(offsetX, offsetZ) || face.isConnected(offsetX, 0)
                            || face.isConnected(0, offsetZ);
                    if (isSubcellOutlined) addSubcell(face, offsetX, offsetZ);
                }
            }
        }

        /**
         * {@code CONNECTED} splits the top face into 9 subcells in a grid of 3 x 3. Each of the 8 outer subcells
         * reaches {@code OUTLINE_WIDTH} blocks in from the edge of the face, and the center subcell fills the rest of
         * the face.
         */
        private void addSubcell(MobOverlayFace face, int offsetX, int offsetZ) {
            final double minX = computeSubcellStart(offsetX);
            final double maxX = 1 - computeSubcellStart(-offsetX);
            final double minZ = computeSubcellStart(offsetZ);
            final double maxZ = 1 - computeSubcellStart(-offsetZ);
            face.addRectangle(minX, minZ, maxX, maxZ, TextureMapping.NONE);
        }

        private double computeSubcellStart(int offset) {
            final double OUTLINE_WIDTH = 1.0 / 16;
            if (offset < 0) return 0;
            return offset == 0 ? OUTLINE_WIDTH : 1 - OUTLINE_WIDTH;
        }
    },

    /** A small square in the middle of an untinted block. */
    SQUARE("square", GL11.GL_QUADS) {

        @Override
        public void addVertices(MobOverlayFace face) {
            final double CENTER = 0.5;
            final double HALF_SIDE = 7.0 / 64;
            face.addRectangle(
                    CENTER - HALF_SIDE,
                    CENTER - HALF_SIDE,
                    CENTER + HALF_SIDE,
                    CENTER + HALF_SIDE,
                    TextureMapping.NONE);
        }
    },

    /** A pufferfish sticker on the block. */
    PUFFERFISH("pufferfish", Palette.STICKER) {

        @Override
        public void addVertices(MobOverlayFace face) {
            face.addRectangle(0, 0, 1, 1, TextureMapping.WHOLE_FACE);
        }
    };

    public static final MobOverlayStyle DEFAULT = CONNECTED;

    private static final float TINT_ALPHA = 0.15F;
    // the square and the outline cover a small part of the block and need more opacity than the tint to stay visible
    private static final float MARK_ALPHA = 0.45F;

    public final int glPrimitive;
    @Nullable
    public final ResourceLocation texture;
    public final Palette palette;
    private final String configName;

    MobOverlayStyle(String configName, int glPrimitive) {
        this.configName = configName;
        this.glPrimitive = glPrimitive;
        this.texture = null;
        this.palette = Palette.OVERLAY;
    }

    MobOverlayStyle(String configName, Palette palette) {
        this.configName = configName;
        this.glPrimitive = GL11.GL_QUADS;
        this.texture = new ResourceLocation("nei", "textures/overlay/" + configName + ".png");
        this.palette = palette;
    }

    public static MobOverlayStyle parseStyle(String rawStyle) {
        for (MobOverlayStyle candidate : values()) {
            if (candidate.formatName().equalsIgnoreCase(rawStyle)) return candidate;
        }
        return DEFAULT;
    }

    public static String formatAllNames() {
        final StringJoiner names = new StringJoiner(", ");
        for (MobOverlayStyle style : values()) {
            names.add(style.formatName());
        }
        return names.toString();
    }

    public String formatName() {
        return configName;
    }

    public float computeAlpha() {
        return switch (this) {
            case CONNECTED -> TINT_ALPHA;
            case SQUARE -> MARK_ALPHA;
            // the lines of X are opaque, and the alpha of PUFFERFISH comes from the PNG
            case X, PUFFERFISH -> 1.0F;
        };
    }

    public boolean needsNeighborSpawnModes() {
        return switch (this) {
            case CONNECTED -> true;
            case X, SQUARE, PUFFERFISH -> false;
        };
    }

    public abstract void addVertices(MobOverlayFace face);

    public enum Palette {
        /** Yellow marks where mobs spawn only at night and red marks where mobs spawn at any time. */
        OVERLAY,
        /** Texture colors with a red tint where mobs spawn at any time. */
        STICKER
    }
}
