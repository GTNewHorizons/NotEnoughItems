package codechicken.nei.moboverlay;

import com.github.bsideup.jabel.Desugar;

/**
 * {@code MobOverlayBox} has the bounds of a {@link MobOverlayScan} box in block coordinates. Each maximum is one block
 * past the last cell of the box.
 */
@Desugar
public record MobOverlayBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}
