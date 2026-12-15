package me.contaria.seedqueue.interfaces;

import net.minecraft.entity.LivingEntity;

/**
 * 1.8.9 SeedQueue uses this to stop a WorldRenderer's chunk builder threads, 1.7.10 builds chunks on the render thread.
 */
public interface SQWorldRenderer {
    /**
     * Moves the chunk renderers to the given entity if it moved to another chunk, see {@code WorldRenderer#method_1374}.
     */
    void seedQueue$updateCameraPosition(LivingEntity entity);

    /**
     * @return The amount of chunk sections that have been built and contain blocks.
     */
    int seedQueue$getCompletedChunkCount();
}
