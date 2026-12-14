package me.contaria.seedqueue.mixin.server;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.debug.SeedQueueDeterminismTest;
import me.contaria.seedqueue.interfaces.SQFileIoThread;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.contaria.seedqueue.mixin.accessor.SnooperAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.class_739;
import net.minecraft.util.FileIoThread;
import net.minecraft.util.snooper.Snooper;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ported from 1.8.9 SeedQueue. Differences for 1.7.10 are marked as such.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements SQMinecraftServer {

    @Shadow
    private boolean loading;

    @Shadow
    private boolean shouldResetWorld;

    @Shadow
    private boolean stopped;

    @Shadow
    @Final
    private Snooper snooper;

    @Unique
    @Nullable
    private volatile SeedQueueEntry seedQueueEntry;

    @Unique
    private volatile boolean pauseScheduled;

    @Unique
    private volatile boolean paused;

    /**
     * 1.7.10: MinecraftServer doesn't keep its thread (1.8 has MinecraftServer#serverThread and #isOnThread).
     */
    @Unique
    @Nullable
    private volatile Thread serverThread;

    /**
     * 1.7.10: total time spent paused, only accessed from the server thread.
     */
    @Unique
    private long pausedMillis;

    @Shadow
    public abstract String getLevelName();

    @Shadow
    public abstract void stopRunning();

    @ModifyExpressionValue(
            method = "startServerThread",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;)Lnet/minecraft/server/class_739;"
            )
    )
    private class_739 modifyServerThreadProperties(class_739 thread) {
        if (SeedQueue.inQueue()) {
            thread.setPriority(SeedQueue.config.serverThreadPriority);
        }
        String name = this.getLevelName();
        if (name.startsWith("Random Speedrun #") || name.startsWith("Set Speedrun #")) {
            thread.setName(thread.getName() + " " + name.substring(name.indexOf('#')));
        } else {
            thread.setName(thread.getName() + " - " + name);
        }
        this.serverThread = thread;
        return thread;
    }

    @WrapWithCondition(
            method = "logProgress",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/apache/logging/log4j/Logger;info(Ljava/lang/String;)V",
                    remap = false
            )
    )
    private boolean suppressProgressLogInQueue(Logger logger, String string) {
        return this.seedQueueEntry == null || this.seedQueueEntry.isLoaded();
    }

    @WrapWithCondition(
            method = "run",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/Thread;sleep(J)V",
                    remap = false
            )
    )
    private boolean doNotSleepInQueue(long ms) {
        return !this.seedQueue$inQueue();
    }

    /**
     * 1.7.10 addition (from 1.16 SeedQueue): queued servers can also pause before and during spawn chunk generation.
     * 1.8.9 SeedQueue only pauses once a world has finished loading, so a world scheduled to pause keeps generating
     * until it is done, for example after leaving the Wall Screen, where more worlds generate at once than while playing.
     */
    @Inject(
            method = "prepareWorlds",
            at = @At("HEAD")
    )
    private void pauseServerBeforeWorldGen(CallbackInfo ci) {
        this.seedQueue$tryPausingServer();
    }

    @Inject(
            method = "prepareWorlds",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/chunk/ServerChunkProvider;getOrGenerateChunk(II)Lnet/minecraft/world/chunk/Chunk;",
                    shift = At.Shift.AFTER
            )
    )
    private void pauseServerDuringWorldGen(CallbackInfo ci) {
        SeedQueueEntry entry = this.seedQueueEntry;
        if (entry != null) {
            entry.onSpawnChunkGenerated();
            this.seedQueue$tryPausingServer();
        }
    }

    /**
     * Development only, see {@link SeedQueueDeterminismTest}.
     */
    @Inject(
            method = "prepareWorlds",
            at = @At("TAIL")
    )
    private void fingerprintSpawnAreaForDeterminismTest(CallbackInfo ci) {
        if (SeedQueueDeterminismTest.ENABLED) {
            SeedQueueDeterminismTest.onSpawnAreaGenerated((MinecraftServer) (Object) this);
        }
    }

    /**
     * Development only, see {@link SeedQueueDeterminismTest}.
     */
    @Inject(
            method = "setupWorld()V",
            at = @At("HEAD")
    )
    private void tickDeterminismTest(CallbackInfo ci) {
        if (SeedQueueDeterminismTest.ENABLED) {
            SeedQueueDeterminismTest.onServerTick((MinecraftServer) (Object) this);
        }
    }

    @WrapOperation(
            method = "run",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/server/MinecraftServer;loading:Z",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void pauseServer(MinecraftServer server, boolean value, Operation<Void> original) {
        // "loading" is a bad mapping and actually means something more like "finishedLoading"
        if (this.loading || !this.seedQueue$inQueue()) {
            original.call(server, value);
            return;
        }

        original.call(server, value);

        SeedQueue.LOGGER.info("Finished loading \"{}\".", this.getLevelName());
        this.seedQueue$tryPausingServer();
        this.seedQueueEntry = null;
    }

    /**
     * 1.7.10 addition: the tick loop counts time spent paused as lag and runs up to 2 seconds (40 ticks) of catch-up
     * ticks right as the player joins. The loop's clock is offset by the time spent paused instead.
     */
    @WrapOperation(
            method = "run",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;getTimeMillis()J"
            )
    )
    private long excludePausedTimeFromTickLoop(Operation<Long> original) {
        return original.call() - this.pausedMillis;
    }

    @Override
    public @Nullable SeedQueueEntry seedQueue$getEntry() {
        return this.seedQueueEntry;
    }

    @Override
    public boolean seedQueue$inQueue() {
        return this.seedQueueEntry != null;
    }

    @Override
    public void seedQueue$setEntry(SeedQueueEntry entry) {
        this.seedQueueEntry = entry;
    }

    @Override
    public boolean seedQueue$shouldPause() {
        SeedQueueEntry entry = this.seedQueueEntry;
        if (entry == null || entry.isLoaded() || entry.isDiscarded()) {
            return false;
        }
        // "loading" is a bad mapping, it means something more like "finishedLoading"
        return this.pauseScheduled || this.loading;
    }

    @Override
    public synchronized void seedQueue$tryPausingServer() {
        if (Thread.currentThread() != this.serverThread) {
            throw new IllegalStateException("Tried to pause the server from another thread!");
        }

        if (!this.seedQueue$shouldPause()) {
            return;
        }

        long pauseStart = System.currentTimeMillis();
        try {
            this.paused = true;
            this.pauseScheduled = false;
            SeedQueue.ping();
            this.wait();
        } catch (InterruptedException e) {
            throw new RuntimeException("Failed to pause server in SeedQueue!", e);
        } finally {
            this.paused = false;
            this.pausedMillis += System.currentTimeMillis() - pauseStart;
        }
    }

    @Override
    public boolean seedQueue$isPaused() {
        return this.paused;
    }

    @Override
    public boolean seedQueue$isScheduledToPause() {
        return this.pauseScheduled;
    }

    @Override
    public synchronized void seedQueue$schedulePause() {
        if (!this.paused) {
            this.pauseScheduled = true;
        }
    }

    @Override
    public synchronized void seedQueue$unpause() {
        this.pauseScheduled = false;
        if (this.paused) {
            this.notify();
            this.paused = false;
        }
    }

    /**
     * 1.8.9 SeedQueue stops discarded servers with FastReset, which skips saving but still closes the worlds in
     * {@code stopServer}. In 1.7.10, {@code ServerWorld#close} closes the region files of every world (RegionIo is global),
     * including the one being played, so discarded servers skip all of {@code stopServer} instead ({@code shouldResetWorld}).
     * <p>
     * 1.7.10: every server creates its snooper timer thread in its constructor, which is only cancelled in
     * {@code stopServer} and only if the snooper became active, so it is cancelled here.
     */
    @Override
    public void seedQueue$discard() {
        this.shouldResetWorld = true;
        ((SnooperAccessor) this.snooper).seedQueue$getTimer().cancel();
        this.stopRunning();
    }

    @Override
    public boolean seedQueue$isStopped() {
        return this.stopped;
    }

    @Override
    public @Nullable Thread seedQueue$getThread() {
        return this.serverThread;
    }

    /**
     * 1.7.10 only, see {@code FileIoThreadMixin}: the IO thread normally pauses 10ms after every chunk it writes, and
     * only stops pausing once a stopping world waits for it in {@code ServerWorld#close}. With SeedQueue a reset
     * stops the played world (about 600 chunks to save) every few seconds, all through the one global IO thread, so
     * it writes without pausing for as long as any server is saving to stop.
     */
    @WrapMethod(
            method = "stopServer"
    )
    private void writeChunksWithoutPausingWhileStopping(Operation<Void> original) {
        SQFileIoThread fileIoThread = (SQFileIoThread) FileIoThread.INSTANCE;
        fileIoThread.seedQueue$startWaiting();
        long start = System.nanoTime();
        try {
            original.call();
        } finally {
            fileIoThread.seedQueue$stopWaiting();
            if (me.contaria.seedqueue.debug.SeedQueueAutoTest.ENABLED) {
                SeedQueue.LOGGER.info("SeedQueue-Debug | {} stopped in {}ms", ((MinecraftServer) (Object) this).getLevelName(), (System.nanoTime() - start) / 1000000);
            }
        }
    }
}
