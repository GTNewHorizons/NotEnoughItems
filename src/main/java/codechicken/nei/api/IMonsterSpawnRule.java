package codechicken.nei.api;

import net.minecraft.world.biome.BiomeGenBase;

public interface IMonsterSpawnRule {

    /**
     * Light and free space are checked by NEI. Called for each block position near the player, so it must be fast.
     */
    boolean canSpawn(BiomeGenBase biome, int x, int y, int z);
}
