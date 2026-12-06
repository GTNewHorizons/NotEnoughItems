package codechicken.nei.moboverlay;

import java.util.StringJoiner;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/** A style is the look of the marks on blocks where mobs can spawn. */
public enum MobOverlayStyle {

    /** NEI's original cross from corner to corner. */
    X("x", Pass.LINES) {

        @Override
        public void addVertices(MobOverlayFace face, Pass pass, MobOverlayLook look) {
            face.addVertex(0, 0);
            face.addVertex(1, 1);
            face.addVertex(1, 0);
            face.addVertex(0, 1);
        }
    },

    /** A light tint and a stronger connected-texture outline around each area of one spawn mode. */
    CONNECTED("connected", Pass.QUADS, Pass.LINES) {

        @Override
        public void addVertices(MobOverlayFace face, Pass pass, MobOverlayLook look) {
            switch (pass) {
                case QUADS -> {
                    face.addFullFace();
                    face.applyColor(Palette.OVERLAY, MARK_ALPHA);
                    addOutline(face, look.computeOutlineWidthBlocks());
                }
                case LINES -> {
                    face.applyColor(Palette.OVERLAY, MARK_ALPHA);
                    // when the camera is below the top face, the depth test discards the pixels of the quads. A GL line
                    // is at least 1 pixel wide on screen, so the pixels of an edge line past the edge of the block pass
                    // the depth test
                    addEdgeLines(face);
                }
            }
        }

        private void addOutline(MobOverlayFace face, double outlineWidth) {
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                    // a corner subcell is drawn when either edge next to the corner is outlined or when the corner is
                    // an inside corner
                    final boolean isSubcellOutlined = face.isConnected(offsetX, offsetZ) || face.isConnected(offsetX, 0)
                            || face.isConnected(0, offsetZ);
                    if (isSubcellOutlined) addSubcell(face, offsetX, offsetZ, outlineWidth);
                }
            }
        }

        /**
         * {@code CONNECTED} splits the top face into 9 subcells in a grid of 3 x 3. Each of the 8 outer subcells
         * reaches {@code outlineWidth} blocks in from the edge of the face, and the center subcell fills the rest of
         * the face.
         */
        private void addSubcell(MobOverlayFace face, int offsetX, int offsetZ, double outlineWidth) {
            final double west = computeSubcellStart(offsetX, outlineWidth);
            final double east = 1 - computeSubcellStart(-offsetX, outlineWidth);
            final double north = computeSubcellStart(offsetZ, outlineWidth);
            final double south = 1 - computeSubcellStart(-offsetZ, outlineWidth);
            face.addVertex(west, north);
            face.addVertex(west, south);
            face.addVertex(east, south);
            face.addVertex(east, north);
        }

        private double computeSubcellStart(int offset, double outlineWidth) {
            if (offset < 0) return 0;
            return offset == 0 ? outlineWidth : 1 - outlineWidth;
        }

        private void addEdgeLines(MobOverlayFace face) {
            for (int offset = -1; offset <= 1; offset += 2) {
                final double edge = offset < 0 ? 0 : 1;
                if (face.isConnected(offset, 0)) {
                    face.addVertex(edge, 0);
                    face.addVertex(edge, 1);
                }
                if (face.isConnected(0, offset)) {
                    face.addVertex(0, edge);
                    face.addVertex(1, edge);
                }
            }
        }
    },

    /** A small square in the middle of an untinted block. */
    SQUARE("square", Pass.QUADS) {

        @Override
        public void addVertices(MobOverlayFace face, Pass pass, MobOverlayLook look) {
            final double CENTER = 0.5;
            final double HALF_SIDE = 7.0 / 64;
            face.addVertex(CENTER - HALF_SIDE, CENTER - HALF_SIDE);
            face.addVertex(CENTER - HALF_SIDE, CENTER + HALF_SIDE);
            face.addVertex(CENTER + HALF_SIDE, CENTER + HALF_SIDE);
            face.addVertex(CENTER + HALF_SIDE, CENTER - HALF_SIDE);
        }
    },

    /** A pufferfish sticker on the block. */
    PUFFERFISH("pufferfish", Palette.STICKER) {

        @Override
        public void addVertices(MobOverlayFace face, Pass pass, MobOverlayLook look) {
            face.addTexturedFace();
        }
    };

    public static final MobOverlayStyle DEFAULT = CONNECTED;

    // the square and the outline cover a small part of the block and need more opacity than the tint to stay visible
    private static final float MARK_ALPHA = 0.45F;

    public final Pass[] passes;
    @Nullable
    public final ResourceLocation texture;
    public final Palette palette;
    private final String configName;

    MobOverlayStyle(String configName, Pass... passes) {
        this.configName = configName;
        this.passes = passes;
        this.texture = null;
        this.palette = Palette.OVERLAY;
    }

    MobOverlayStyle(String configName, Palette palette) {
        this.configName = configName;
        this.passes = new Pass[] { Pass.QUADS };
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

    public float computeAlpha(MobOverlayLook look) {
        return switch (this) {
            case CONNECTED -> look.computeTintAlpha();
            case SQUARE -> look.computeScaledAlpha(MARK_ALPHA);
            // the lines of X are opaque, and the alpha of PUFFERFISH comes from the PNG
            case X, PUFFERFISH -> 1.0F;
        };
    }

    public float computeLineWidth() {
        return switch (this) {
            // when the GL driver can't draw a line wider than 1 pixel, Angelica draws each wider line with a geometry
            // shader
            case CONNECTED -> 1.0F;
            case X, SQUARE, PUFFERFISH -> 1.5F;
        };
    }

    public boolean hasPass(Pass pass) {
        for (Pass candidate : passes) {
            if (candidate == pass) return true;
        }
        return false;
    }

    public boolean needsNeighborSpawnModes() {
        return switch (this) {
            case CONNECTED -> true;
            case X, SQUARE, PUFFERFISH -> false;
        };
    }

    public abstract void addVertices(MobOverlayFace face, Pass pass, MobOverlayLook look);

    public enum Pass {

        QUADS(GL11.GL_QUADS),
        LINES(GL11.GL_LINES);

        public final int glPrimitive;

        Pass(int glPrimitive) {
            this.glPrimitive = glPrimitive;
        }
    }

    public enum Palette {
        /** Yellow marks where mobs spawn only at night and red marks where mobs spawn at any time. */
        OVERLAY,
        /** Texture colors with a red tint where mobs spawn at any time. */
        STICKER
    }
}
