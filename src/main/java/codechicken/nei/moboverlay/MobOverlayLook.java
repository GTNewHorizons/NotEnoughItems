package codechicken.nei.moboverlay;

import com.github.bsideup.jabel.Desugar;

/**
 * {@code MobOverlayLook} has the settings and the camera height that the compiled marks of the mob spawn overlay depend
 * on. {@code tint} is the alpha of the {@link MobOverlayStyle#CONNECTED} tint, and {@link #MAX_TINT} is opaque.
 * {@code outlineWidth} is in 64ths of a block. {@code minLineY} is the lowest block y whose marks get the edge lines of
 * {@link MobOverlayStyle#CONNECTED}.
 */
@Desugar
public record MobOverlayLook(MobOverlayStyle style, int tint, int outlineWidth, int minLineY) {

    public static final int MAX_TINT = 255;
    public static final int DEFAULT_TINT = 38;
    public static final int MIN_OUTLINE_WIDTH = 1;
    public static final int MAX_OUTLINE_WIDTH = 16;
    public static final int DEFAULT_OUTLINE_WIDTH = 4;
    public static final MobOverlayLook DEFAULT = new MobOverlayLook(
            MobOverlayStyle.DEFAULT,
            DEFAULT_TINT,
            DEFAULT_OUTLINE_WIDTH,
            0);

    public boolean matches(MobOverlayStyle otherStyle, int otherTint, int otherOutlineWidth, int otherMinLineY) {
        return style == otherStyle && tint == otherTint
                && outlineWidth == otherOutlineWidth
                && minLineY == otherMinLineY;
    }

    public float computeTintAlpha() {
        return (float) tint / MAX_TINT;
    }

    public float computeScaledAlpha(float defaultAlpha) {
        return Math.min(1, defaultAlpha * tint / DEFAULT_TINT);
    }

    public double computeOutlineWidthBlocks() {
        final double OUTLINE_WIDTH_UNITS_PER_BLOCK = 64;
        return outlineWidth / OUTLINE_WIDTH_UNITS_PER_BLOCK;
    }
}
