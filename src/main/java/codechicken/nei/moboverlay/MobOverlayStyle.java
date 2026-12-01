package codechicken.nei.moboverlay;

import java.util.Locale;
import java.util.StringJoiner;

import javax.annotation.Nullable;

import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/**
 * Each style is a mark drawn on every block where mobs can spawn. {@code world.overlays.mobOverlayStyle} is saved as
 * {@link #formatName()}.
 */
public enum MobOverlayStyle {

    /** NEI's original cross from corner to corner. */
    X(GL11.GL_LINES) {

        @Override
        public void addVertices(MobOverlayFace face) {
            face.addVertex(0, 0);
            face.addVertex(1, 1);
            face.addVertex(1, 0);
            face.addVertex(0, 1);
        }
    },

    /** A light tint and a stronger connected-texture outline around each area of one spawn mode. */
    CONNECTED(GL11.GL_QUADS) {

        @Override
        public void addVertices(MobOverlayFace face) {
            final double OUTLINE_WIDTH = 1.0 / 16;
            face.addFullFace();
            face.applyColor(Colouring.OVERLAY, MARK_ALPHA);
            for (int offsetX = -1; offsetX <= 1; offsetX++) {
                for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                    // a corner cell is drawn when either edge next to the corner is outlined or when the corner is an
                    // inside corner
                    final boolean isOutline = !(face.isJoined(offsetX, offsetZ) && face.isJoined(offsetX, 0)
                            && face.isJoined(0, offsetZ));
                    if (isOutline) face.addCell(offsetX, offsetZ, OUTLINE_WIDTH);
                }
            }
        }
    },

    /** A small square in the middle of an untinted block. */
    SQUARE(GL11.GL_QUADS) {

        @Override
        public void addVertices(MobOverlayFace face) {
            final double CENTRE = 0.5;
            final double HALF_SIDE = 7.0 / 64;
            face.addVertex(CENTRE - HALF_SIDE, CENTRE - HALF_SIDE);
            face.addVertex(CENTRE - HALF_SIDE, CENTRE + HALF_SIDE);
            face.addVertex(CENTRE + HALF_SIDE, CENTRE + HALF_SIDE);
            face.addVertex(CENTRE + HALF_SIDE, CENTRE - HALF_SIDE);
        }
    },

    /** A pufferfish sticker on the block. */
    PUFFERFISH("pufferfish", Colouring.STICKER) {

        @Override
        public void addVertices(MobOverlayFace face) {
            face.addTexturedFace();
        }
    };

    public static final MobOverlayStyle DEFAULT = CONNECTED;

    private static final float TINT_ALPHA = 0.15F;
    // the square and the outline cover a small part of the block and need more opacity than the tint to stay visible
    private static final float MARK_ALPHA = 0.45F;

    public final int glMode;
    @Nullable
    public final ResourceLocation texture;
    public final Colouring colouring;

    MobOverlayStyle(int glMode) {
        this.glMode = glMode;
        this.texture = null;
        this.colouring = Colouring.OVERLAY;
    }

    MobOverlayStyle(String textureName, Colouring colouring) {
        this.glMode = GL11.GL_QUADS;
        this.texture = new ResourceLocation("nei", "textures/overlay/" + textureName + ".png");
        this.colouring = colouring;
    }

    /** Case-insensitive. Returns {@link #DEFAULT} for an unknown name. */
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
        return name().toLowerCase(Locale.ROOT);
    }

    public float computeAlpha() {
        return switch (this) {
            case CONNECTED -> TINT_ALPHA;
            case SQUARE -> MARK_ALPHA;
            // the lines of X are opaque, and the alpha of PUFFERFISH comes from the PNG
            case X, PUFFERFISH -> 1.0F;
        };
    }

    public boolean hasOutline() {
        return switch (this) {
            case CONNECTED -> true;
            case X, SQUARE, PUFFERFISH -> false;
        };
    }

    public abstract void addVertices(MobOverlayFace face);

    public enum Colouring {
        /** Yellow marks where mobs spawn only at night and red marks where mobs spawn at any time. */
        OVERLAY,
        /** Texture colours with a red tint where mobs spawn at any time. */
        STICKER
    }
}
