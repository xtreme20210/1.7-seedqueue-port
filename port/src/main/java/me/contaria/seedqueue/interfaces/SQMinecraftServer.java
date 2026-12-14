package me.contaria.seedqueue.interfaces;

import me.contaria.seedqueue.SeedQueueEntry;
import org.jetbrains.annotations.Nullable;

public interface SQMinecraftServer {

    /**
     * @return The {@link SeedQueueEntry} of this server while it is in queue, null once it has finished loading.
     */
    @Nullable
    SeedQueueEntry seedQueue$getEntry();

    /**
     * @return True if this server was created by SeedQueue and has not finished loading yet.
     */
    boolean seedQueue$inQueue();

    void seedQueue$setEntry(SeedQueueEntry entry);

    void seedQueue$tryPausingServer();

    boolean seedQueue$shouldPause();

    boolean seedQueue$isPaused();

    boolean seedQueue$isScheduledToPause();

    void seedQueue$schedulePause();

    void seedQueue$unpause();

    boolean seedQueue$isDiscarded();

    /**
     * Stops this server without saving.
     */
    void seedQueue$discard();

    @Nullable
    Thread seedQueue$getThread();

    /**
     * {@code MinecraftServer#isStopped} only exists on the dedicated server.
     */
    boolean seedQueue$isStopped();

    int seedQueue$incrementAndGetEntityID();
}
