package me.contaria.seedqueue.interfaces;

import net.minecraft.block.Block;
import net.minecraft.world.gen.feature.BigTreeFeature;

/**
 * 1.7.10: biomes have a top block, a top block meta and a base block (1.8.9 has top and base BlockStates).
 */
public interface SQBiome {
    Block seedQueue$getTopBlock();

    void seedQueue$setTopBlock(Block block);

    int seedQueue$getTopMeta();

    void seedQueue$setTopMeta(int meta);

    Block seedQueue$getBaseBlock();

    void seedQueue$setBaseBlock(Block block);

    BigTreeFeature seedQueue$getBigTreeFeature();
}
