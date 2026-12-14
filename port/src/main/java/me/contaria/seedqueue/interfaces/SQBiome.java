package me.contaria.seedqueue.interfaces;

import net.minecraft.block.Block;

/**
 * Per-thread surface blocks of a biome, see {@code BiomeMixin}.
 */
public interface SQBiome {
    Block seedQueue$getTopBlock();

    int seedQueue$getTopMeta();

    Block seedQueue$getBaseBlock();

    void seedQueue$setTopBlock(Block block);

    void seedQueue$setTopMeta(int meta);

    void seedQueue$setBaseBlock(Block block);
}
