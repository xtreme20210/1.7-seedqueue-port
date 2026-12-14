package me.contaria.seedqueue.mixin.server;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.debug.SeedQueueDeterminismTest;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.contaria.seedqueue.mixin.accessor.EntityAccessor;
import me.contaria.seedqueue.mixin.accessor.SnooperAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.snooper.Snooper;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicInteger;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements SQMinecraftServer {

    /**
     * The server whose thread is the current thread, see {@link #getServerForCurrentThread}.
     */
    @Unique
    private static final ThreadLocal<MinecraftServer> seedQueue$CURRENT_SERVER = new ThreadLocal<>();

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

    @Unique
    @Nullable
    private volatile Thread serverThread;

    /**
     * Total time spent paused, only accessed from the server thread.
     */
    @Unique
    private long pausedMillis;

    @Unique
    private final AtomicInteger maxEntityId = new AtomicInteger(EntityAccessor.seedQueue$getEntityCount());

    @Shadow
    public abstract String getLevelName();

    @Shadow
    public abstract void stopRunning();

    /**
     * {@link MinecraftServer#getServer} is a static used all over the game (nether portals, commands, skulls, command blocks).
     * Every server sets it in its constructor, so queued servers must not overwrite the one the player is on.
     * It is set to the queued server once that is played, see {@code MinecraftClientMixin}.
     */
    @WrapWithCondition(
            method = "<init>",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/server/MinecraftServer;instance:Lnet/minecraft/server/MinecraftServer;",
                    opcode = Opcodes.PUTSTATIC
            )
    )
    private boolean doNotReplaceInstanceInQueue(MinecraftServer server) {
        return !SeedQueue.inQueue();
    }

    /**
     * Code running on a server thread always gets its own server from {@link MinecraftServer#getServer}.
     */
    @Inject(
            method = "getServer",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void getServerForCurrentThread(CallbackInfoReturnable<MinecraftServer> cir) {
        MinecraftServer server = seedQueue$CURRENT_SERVER.get();
        if (server != null) {
            cir.setReturnValue(server);
        }
    }

    @Inject(
            method = "run",
            at = @At("HEAD")
    )
    private void setupServerThread(CallbackInfo ci) {
        Thread thread = Thread.currentThread();
        this.serverThread = thread;
        seedQueue$CURRENT_SERVER.set((MinecraftServer) (Object) this);

        String name = this.getLevelName();
        if (name != null) {
            if (name.startsWith("Random Speedrun #") || name.startsWith("Set Speedrun #")) {
                thread.setName(thread.getName() + " " + name.substring(name.indexOf('#')));
            } else {
                thread.setName(thread.getName() + " - " + name);
            }
        }
        if (this.seedQueue$inQueue()) {
            thread.setPriority(SeedQueue.config.serverThreadPriority);
        }
    }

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

    @Inject(
            method = "setupWorld()V",
            at = @At("HEAD")
    )
    private void tickDeterminismTest(CallbackInfo ci) {
        if (SeedQueueDeterminismTest.ENABLED) {
            SeedQueueDeterminismTest.onServerTick((MinecraftServer) (Object) this);
        }
    }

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
     * "loading" is a bad mapping, it means "finished loading". It is set to true at the end of every iteration of the
     * tick loop, so the first time it is set the world is ready to be joined.
     * Queued servers pause here until they are played or discarded.
     */
    @WrapOperation(
            method = "run",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/server/MinecraftServer;loading:Z",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void pauseServer(MinecraftServer server, boolean value, Operation<Void> original) {
        if (this.loading || this.seedQueueEntry == null) {
            original.call(server, value);
            return;
        }

        original.call(server, value);

        SeedQueue.LOGGER.info("Finished loading \"{}\".", this.getLevelName());
        SeedQueue.ping();
        this.seedQueue$tryPausingServer();
        this.seedQueueEntry = null;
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
        if (this.serverThread != null) {
            throw new IllegalStateException("Tried to set the SeedQueueEntry after the server thread was started!");
        }
        this.seedQueueEntry = entry;
    }

    @Override
    public boolean seedQueue$shouldPause() {
        SeedQueueEntry entry = this.seedQueueEntry;
        if (entry == null) {
            return false;
        }
        if (entry.isLoaded() || entry.isDiscarded()) {
            return false;
        }
        if (this.pauseScheduled || entry.isReady()) {
            return true;
        }
        if (!SeedQueue.config.shouldUseWall() || entry.isLocked()) {
            return false;
        }
        if (SeedQueue.config.resumeOnFilledQueue && entry.isMaxWorldGenerationReached() && SeedQueue.isFull()) {
            return false;
        }
        if (SeedQueue.config.maxWorldGenerationPercentage < 100 && entry.getProgressPercentage() >= SeedQueue.config.maxWorldGenerationPercentage) {
            entry.setMaxWorldGenerationReached();
            return true;
        }
        return false;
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

    /**
     * The tick loop counts time spent paused as lag and runs up to 2 seconds (40 ticks) of catch-up ticks
     * right as the player joins. The loop's clock is offset by the time spent paused instead.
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

    @Override
    public boolean seedQueue$isDiscarded() {
        SeedQueueEntry entry = this.seedQueueEntry;
        return entry != null && entry.isDiscarded();
    }

    @Override
    public void seedQueue$discard() {
        // makes stopServer skip saving players and worlds and closing the worlds
        this.shouldResetWorld = true;
        // the snooper timer thread is only cancelled in stopServer and only if the snooper became active (after 100 ticks),
        // so every discarded world would otherwise leak a thread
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

    @Override
    public int seedQueue$incrementAndGetEntityID() {
        return this.maxEntityId.getAndIncrement();
    }
}
