package me.contaria.seedqueue.interfaces;

import me.contaria.seedqueue.SeedQueueEntry;
import org.jetbrains.annotations.Nullable;

public interface SQMinecraftServer {

    @Nullable
    SeedQueueEntry seedQueue$getEntry();

    boolean seedQueue$inQueue();

    void seedQueue$setEntry(SeedQueueEntry entry);

    void seedQueue$tryPausingServer();

    boolean seedQueue$shouldPause();

    boolean seedQueue$isPaused();

    boolean seedQueue$isScheduledToPause();

    void seedQueue$schedulePause();

    void seedQueue$unpause();

    /**
     * 1.7.10: stops a discarded server without saving, see MinecraftServerMixin.
     */
    void seedQueue$discard();

    /**
     * 1.7.10: {@code MinecraftServer#isStopped} only exists on the dedicated server.
     */
    boolean seedQueue$isStopped();

    /**
     * 1.7.10: MinecraftServer doesn't keep its thread (1.8 has MinecraftServer#serverThread).
     */
    @Nullable
    Thread seedQueue$getThread();
}
