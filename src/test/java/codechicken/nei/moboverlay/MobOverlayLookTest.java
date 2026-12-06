package codechicken.nei.moboverlay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * {@link MobOverlayLook} turns the tint and outline width settings into the alpha and the width that
 * {@link MobOverlayStyle#CONNECTED} draws with.
 */
class MobOverlayLookTest {

    private static final long SEED = 512;
    private static final int RANDOM_CASES = 400;

    @Test
    void tintAlphaRisesFromTransparentToOpaque() {
        float previousAlpha = -1;
        for (int tint = 0; tint <= MobOverlayLook.MAX_TINT; tint++) {
            final float alpha = lookWithTint(tint).computeTintAlpha();
            assertTrue(alpha > previousAlpha, "tint " + tint);
            previousAlpha = alpha;
        }
        assertEquals(0, lookWithTint(0).computeTintAlpha());
        assertEquals(1, lookWithTint(MobOverlayLook.MAX_TINT).computeTintAlpha());
    }

    @Test
    void scaledAlphaRisesWithTintFromTheDefaultAlpha() {
        final Random random = new Random(SEED);
        for (int i = 0; i < RANDOM_CASES; i++) {
            final float defaultAlpha = i == 0 ? 1 : random.nextFloat();
            final float FLOAT_TOLERANCE = 1e-6F;
            assertEquals(
                    defaultAlpha,
                    lookWithTint(MobOverlayLook.DEFAULT_TINT).computeScaledAlpha(defaultAlpha),
                    FLOAT_TOLERANCE);
            assertEquals(0, lookWithTint(0).computeScaledAlpha(defaultAlpha));
            float previousAlpha = 0;
            for (int tint = 0; tint <= MobOverlayLook.MAX_TINT; tint++) {
                final float alpha = lookWithTint(tint).computeScaledAlpha(defaultAlpha);
                assertTrue(alpha >= previousAlpha && alpha <= 1, "tint " + tint + ", default alpha " + defaultAlpha);
                previousAlpha = alpha;
            }
        }
    }

    /** The west and east outline subcells of a face don't overlap, and the north and south subcells don't either. */
    @Test
    void outlineSubcellsLeaveTheCenterOfTheFace() {
        for (int width = MobOverlayLook.MIN_OUTLINE_WIDTH; width <= MobOverlayLook.MAX_OUTLINE_WIDTH; width++) {
            final double widthBlocks = new MobOverlayLook(
                    MobOverlayStyle.CONNECTED,
                    MobOverlayLook.DEFAULT_TINT,
                    width,
                    0).computeOutlineWidthBlocks();
            assertTrue(widthBlocks > 0 && 2 * widthBlocks < 1, "width " + width);
        }
    }

    @Test
    void matchesAgreesWithEquals() {
        final Random random = new Random(SEED);
        final MobOverlayLook defaultCopy = new MobOverlayLook(
                MobOverlayStyle.DEFAULT,
                MobOverlayLook.DEFAULT_TINT,
                MobOverlayLook.DEFAULT_OUTLINE_WIDTH,
                0);
        assertTrue(
                MobOverlayLook.DEFAULT.matches(
                        defaultCopy.style(),
                        defaultCopy.tint(),
                        defaultCopy.outlineWidth(),
                        defaultCopy.minLineY()));
        assertEquals(MobOverlayLook.DEFAULT, defaultCopy);
        for (int i = 0; i < RANDOM_CASES; i++) {
            final MobOverlayLook look = generateLook(random);
            final MobOverlayLook other = generateLook(random);
            assertEquals(
                    look.equals(other),
                    look.matches(other.style(), other.tint(), other.outlineWidth(), other.minLineY()),
                    look + " " + other);
        }
    }

    private static MobOverlayLook lookWithTint(int tint) {
        return new MobOverlayLook(MobOverlayStyle.CONNECTED, tint, MobOverlayLook.DEFAULT_OUTLINE_WIDTH, 0);
    }

    /** The ranges are small, so one pair of looks in sixteen is equal. */
    private static MobOverlayLook generateLook(Random random) {
        final MobOverlayStyle[] styles = { MobOverlayStyle.CONNECTED, MobOverlayStyle.X };
        return new MobOverlayLook(
                styles[random.nextInt(styles.length)],
                MobOverlayLook.DEFAULT_TINT + random.nextInt(2),
                MobOverlayLook.DEFAULT_OUTLINE_WIDTH + random.nextInt(2),
                random.nextInt(2));
    }
}
