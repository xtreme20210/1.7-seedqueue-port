package me.contaria.seedqueue.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.SeedQueueResourcePack;
import me.contaria.seedqueue.debug.SeedQueueAutoTest;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.mixin.accessor.MinecraftServerAccessor;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.MusicTracker;
import net.minecraft.resource.ResourcePack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.SaveHandler;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.level.storage.LevelStorageAccess;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = MinecraftClient.class, priority = 500)
public abstract class MinecraftClientMixin {

    @Shadow
    private IntegratedServer server;

    @Shadow
    public Screen currentScreen;

    @Shadow
    private List<ResourcePack> resourcePacks;

    /**
     * Legacy Fabric Loader does not load mod assets, see {@link SeedQueueResourcePack}.
     */
    @Inject(
            method = "reloadResources",
            at = @At("HEAD")
    )
    private void addSeedQueueResources(CallbackInfo ci) {
        if (!this.resourcePacks.contains(SeedQueueResourcePack.INSTANCE)) {
            this.resourcePacks.add(SeedQueueResourcePack.INSTANCE);
        }
    }

    /**
     * On the SeedQueue thread, Atum's world creation ends in this method. Instead of joining the world,
     * create the server in the background and queue it.
     */
    @Inject(
            method = "startIntegratedServer",
            at = @At("HEAD"),
            cancellable = true
    )
    private void createQueuedServer(String worldName, String levelName, LevelInfo levelInfo, CallbackInfo ci) {
        if (SeedQueue.inQueue()) {
            SeedQueue.createQueuedServer((MinecraftClient) (Object) this, worldName, levelName, levelInfo);
            ci.cancel();
        }
    }

    /**
     * Creating a save handler writes a new session.lock. Vanilla creates the server (and its save handler) after this,
     * but a queued server already exists, so a new save handler would take the lock away from it and
     * every chunk save of the played world would fail ("The save is being accessed from another location").
     */
    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/storage/LevelStorageAccess;createSaveHandler(Ljava/lang/String;Z)Lnet/minecraft/world/SaveHandler;"
            )
    )
    private SaveHandler useQueuedServerSaveHandler(LevelStorageAccess storage, String worldName, boolean createPlayerDataDir, Operation<SaveHandler> original) {
        SeedQueueEntry entry = SeedQueue.currentEntry;
        if (entry != null && entry.getServer().worlds != null && entry.getServer().worlds[0] != null) {
            return entry.getServer().worlds[0].getSaveHandler();
        }
        // if the server has not created its worlds yet, its save handler is created after this one, like in vanilla
        return original.call(storage, worldName, createPlayerDataDir);
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/MinecraftClient;Ljava/lang/String;Ljava/lang/String;Lnet/minecraft/world/level/LevelInfo;)Lnet/minecraft/server/integrated/IntegratedServer;"
            )
    )
    private IntegratedServer loadQueuedServer(MinecraftClient client, String worldName, String levelName, LevelInfo levelInfo, Operation<IntegratedServer> original) {
        SeedQueueEntry entry = SeedQueue.currentEntry;
        if (entry != null) {
            return entry.getServer();
        }
        return original.call(client, worldName, levelName, levelInfo);
    }

    @WrapWithCondition(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/integrated/IntegratedServer;startServerThread()V"
            )
    )
    private boolean doNotStartQueuedServerTwice(IntegratedServer server) {
        return SeedQueue.currentEntry == null;
    }

    @Inject(
            method = "startIntegratedServer",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/MinecraftClient;server:Lnet/minecraft/server/integrated/IntegratedServer;",
                    opcode = Opcodes.PUTFIELD,
                    shift = At.Shift.AFTER
            )
    )
    private void loadQueuedEntry(CallbackInfo ci) {
        SeedQueueEntry entry = SeedQueue.currentEntry;
        if (entry != null) {
            MinecraftServerAccessor.seedQueue$setInstance(this.server);
            entry.load();
        }
    }

    /**
     * Vanilla polls the server every 200ms while it loads. A queued world is usually already finished,
     * so poll much more often to not waste up to 200ms per reset.
     */
    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/Thread;sleep(J)V",
                    remap = false
            )
    )
    private void pollQueuedServerFaster(long millis, Operation<Void> original) {
        // vanilla waits forever if the server crashes while loading, fail the autotest instead of hanging
        if (SeedQueueAutoTest.ENABLED && ((SQMinecraftServer) this.server).seedQueue$isStopped()) {
            throw new IllegalStateException("SeedQueue-AutoTest | The integrated server stopped while loading!");
        }
        original.call(SeedQueue.currentEntry != null ? 5L : millis);
    }

    @WrapWithCondition(
            method = {
                    "startIntegratedServer",
                    "connect(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/System;gc()V",
                    remap = false
            )
    )
    private boolean skipGarbageCollectionOnReset() {
        // with many worlds in memory a full gc is expensive, and every reset runs it twice
        return !SeedQueue.isActive();
    }

    /**
     * When leaving a world, vanilla asks the server to stop and then immediately closes every open region file,
     * while the stopping server may still be saving chunks on the IO thread ("java.io.IOException: Stream Closed").
     * Vanilla mostly gets away with it because of the System.gc() that follows, which SeedQueue skips.
     * <p>
     * A stopping integrated server closes the region files itself after waiting for the IO thread
     * ({@code ServerWorld#close}), so this is redundant and skipped while SeedQueue is active.
     */
    @WrapWithCondition(
            method = "connect(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/storage/LevelStorageAccess;clearAll()V"
            )
    )
    private boolean doNotCloseRegionFilesOfStoppingServer(LevelStorageAccess storage) {
        return !SeedQueue.isActive();
    }

    @Inject(
            method = "startIntegratedServer",
            at = @At("TAIL")
    )
    private void startSeedQueue(CallbackInfo ci) {
        // SeedQueue is started after one world has been created, like in 1.16
        if (Atum.isRunning && !SeedQueue.isActive()) {
            SeedQueue.start();
        } else {
            SeedQueue.ping();
        }
    }

    /**
     * Atum's world creation opens screens, which must never happen from the SeedQueue thread.
     */
    @Inject(
            method = "setScreen",
            at = @At("HEAD"),
            cancellable = true
    )
    private void cancelSetScreenInQueue(Screen screen, CallbackInfo ci) {
        if (SeedQueue.inQueue()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setScreen",
            at = @At("RETURN")
    )
    private void pingSeedQueueThreadOnOpeningWall(Screen screen, CallbackInfo ci) {
        if (screen instanceof SeedQueueWallScreen) {
            SeedQueue.ping();
        }
    }

    @Inject(
            method = "runGameLoop",
            at = @At("HEAD")
    )
    private void runClientTasks(CallbackInfo ci) {
        SeedQueue.runClientThreadTasks();
    }

    /**
     * Like 1.16 SeedQueue (after swapping buffers), Wall Screen upkeep runs once per frame after it has been rendered.
     */
    @Inject(
            method = "runGameLoop",
            at = @At("TAIL")
    )
    private void finishRenderingWall(CallbackInfo ci) {
        if (this.currentScreen instanceof SeedQueueWallScreen) {
            SeedQueueWallScreen wall = (SeedQueueWallScreen) this.currentScreen;
            wall.joinScheduledInstance();
            wall.populateResetCooldowns();
            wall.tickBenchmark();
        }
    }

    @Inject(
            method = "tick",
            at = @At("HEAD")
    )
    private void tickSeedQueue(CallbackInfo ci) {
        SeedQueue.tick();
    }

    @Inject(
            method = "getMaxFramerate",
            at = @At("HEAD"),
            cancellable = true
    )
    private void modifyFPSOnWall(CallbackInfoReturnable<Integer> cir) {
        if (SeedQueue.isOnWall()) {
            cir.setReturnValue(SeedQueue.config.wallFPS);
        }
    }

    @WrapWithCondition(
            method = "runGameLoop",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/Thread;yield()V",
                    remap = false
            )
    )
    private boolean doNotYieldRenderThreadOnWall() {
        // because of the increased amount of threads when using SeedQueue,
        // not yielding the render thread results in a much smoother experience on the Wall Screen
        return !SeedQueue.isOnWall();
    }

    @WrapWithCondition(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/sound/MusicTracker;tick()V"
            )
    )
    private boolean doNotPlayMusicOnWall(MusicTracker musicTracker) {
        return !SeedQueue.isOnWall();
    }

    @Inject(
            method = "stop",
            at = @At("HEAD")
    )
    private void shutdownQueue(CallbackInfo ci) {
        try {
            SeedQueue.stop();
        } catch (Throwable t) {
            SeedQueue.LOGGER.error("Failed to stop SeedQueue!", t);
        }
    }
}
