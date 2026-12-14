package me.contaria.seedqueue.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.SeedQueueResourcePack;
import me.contaria.seedqueue.debug.SeedQueueAutoTest;
import me.contaria.seedqueue.debug.SeedQueueDeterminismTest;
import me.contaria.seedqueue.debug.SeedQueueSoakTest;
import me.contaria.seedqueue.debug.SeedQueueSystemInfo;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.resource.ResourcePack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.SaveHandler;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.level.LevelProperties;
import net.minecraft.world.level.storage.LevelStorageAccess;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Ported from 1.8.9 SeedQueue, whose {@code startIntegratedServer} is the same as 1.7.10's.
 * <p>
 * On the SeedQueue thread, Atum's world creation runs vanilla {@code startIntegratedServer}: the world is not
 * disconnected, level.dat is written and the server is created, but instead of joining, the server is queued.
 * When an entry is played, {@code startIntegratedServer} runs again with the queued server and its save handler.
 * <p>
 * Additions for 1.7.10 are marked as such.
 */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {

    @Shadow
    private IntegratedServer server;

    @Shadow
    public Screen currentScreen;

    @Shadow
    private List<ResourcePack> resourcePacks;

    /**
     * 1.7.10: Legacy Fabric Loader does not load mod assets, see {@link SeedQueueResourcePack}.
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
     * Development only: lets {@code SeedQueueDeterminismTest} choose the seeds of queued worlds.
     */
    @ModifyVariable(
            method = "startIntegratedServer",
            at = @At("HEAD"),
            argsOnly = true
    )
    private LevelInfo overrideLevelInfoForDeterminismTest(LevelInfo levelInfo) {
        if (SeedQueueDeterminismTest.ENABLED && SeedQueue.inQueue() && levelInfo != null) {
            return SeedQueueDeterminismTest.overrideLevelInfo(levelInfo);
        }
        return levelInfo;
    }

    @WrapWithCondition(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;connect(Lnet/minecraft/client/world/ClientWorld;)V"
            )
    )
    private boolean doNotDisconnectInQueue(MinecraftClient instance, ClientWorld world) {
        return !SeedQueue.inQueue();
    }

    @WrapWithCondition(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/System;gc()V",
                    remap = false
            )
    )
    private boolean doNotGcInQueue() {
        return !SeedQueue.inQueue() && SeedQueue.currentEntry == null;
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/storage/LevelStorageAccess;createSaveHandler(Ljava/lang/String;Z)Lnet/minecraft/world/SaveHandler;"
            )
    )
    private SaveHandler loadSaveHandler(LevelStorageAccess storage, String worldName, boolean createPlayerDataDir, Operation<SaveHandler> original, @Share("saveHandler") LocalRef<SaveHandler> saveHandler) {
        if (SeedQueue.inQueue()) {
            saveHandler.set(original.call(storage, worldName, createPlayerDataDir));
            return saveHandler.get();
        }
        if (SeedQueue.currentEntry != null) {
            // creating a new save handler would write a new session.lock and take it away from the queued server,
            // every chunk save of the played world would then fail
            return SeedQueue.currentEntry.getSaveHandler();
        }
        return original.call(storage, worldName, createPlayerDataDir);
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/world/level/LevelInfo;Ljava/lang/String;)Lnet/minecraft/world/level/LevelProperties;"
            )
    )
    private LevelProperties saveLevelProperties(LevelInfo levelInfo, String worldName, Operation<LevelProperties> original, @Share("levelProperties") LocalRef<LevelProperties> levelProperties) {
        if (SeedQueue.inQueue()) {
            levelProperties.set(original.call(levelInfo, worldName));
            return levelProperties.get();
        }
        if (SeedQueue.currentEntry != null) {
            return SeedQueue.currentEntry.getLevelProperties();
        }
        return original.call(levelInfo, worldName);
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/SaveHandler;getLevelProperties()Lnet/minecraft/world/level/LevelProperties;"
            )
    )
    private LevelProperties doNotReadLevelProperties(SaveHandler saveHandler, Operation<LevelProperties> original) {
        if (SeedQueue.inQueue() || SeedQueue.currentEntry != null) {
            return null;
        }
        return original.call(saveHandler);
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/MinecraftClient;Ljava/lang/String;Ljava/lang/String;Lnet/minecraft/world/level/LevelInfo;)Lnet/minecraft/server/integrated/IntegratedServer;"
            )
    )
    private IntegratedServer loadServer(MinecraftClient client, String worldName, String levelName, LevelInfo levelInfo, Operation<IntegratedServer> original) {
        if (!SeedQueue.inQueue() && SeedQueue.currentEntry != null) {
            IntegratedServer server = SeedQueue.currentEntry.getServer();
            Thread thread = ((SQMinecraftServer) server).seedQueue$getThread();
            if (thread != null) {
                thread.setPriority(Thread.NORM_PRIORITY);
            }
            return server;
        }
        return original.call(client, worldName, levelName, levelInfo);
    }

    @WrapOperation(
            method = "startIntegratedServer",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/MinecraftClient;server:Lnet/minecraft/server/integrated/IntegratedServer;",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void queueServer(MinecraftClient client, IntegratedServer server, Operation<Void> original, @Local(argsOnly = true, ordinal = 0) String worldName, @Local(argsOnly = true, ordinal = 1) String levelName, @Local(argsOnly = true) LevelInfo levelInfo, @Share("saveHandler") LocalRef<SaveHandler> saveHandler, @Share("levelProperties") LocalRef<LevelProperties> levelProperties) {
        if (SeedQueue.inQueue()) {
            if (SeedQueueSoakTest.ENABLED) {
                SeedQueueSoakTest.track(server);
            }
            SeedQueue.add(new SeedQueueEntry(server, worldName, levelName, saveHandler.get(), levelProperties.get(), levelInfo));
            server.startServerThread();
            return;
        }
        original.call(client, server);
        if (SeedQueue.currentEntry != null) {
            SeedQueue.currentEntry.load();
        }
    }

    @Inject(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/integrated/IntegratedServer;startServerThread()V"
            ),
            cancellable = true
    )
    private void cancelJoiningWorld(CallbackInfo ci) {
        if (SeedQueue.inQueue()) {
            ci.cancel();
        }
    }

    @WrapWithCondition(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/integrated/IntegratedServer;startServerThread()V"
            )
    )
    private boolean doNotStartServerTwice(IntegratedServer server) {
        return SeedQueue.currentEntry == null;
    }

    /**
     * Development only: vanilla waits forever if the server crashes while loading, fail the tests instead of hanging.
     */
    @Inject(
            method = "startIntegratedServer",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/lang/Thread;sleep(J)V",
                    remap = false
            )
    )
    private void failTestsOnCrashedServer(CallbackInfo ci) {
        if (SeedQueueAutoTest.ENABLED && ((SQMinecraftServer) this.server).seedQueue$isStopped()) {
            throw new IllegalStateException("SeedQueue-AutoTest | The integrated server stopped while loading!");
        }
    }

    @Inject(
            method = "startIntegratedServer",
            at = @At("TAIL")
    )
    private void pingSeedQueueThreadOnLoadingWorld(CallbackInfo ci) {
        if (!SeedQueue.inQueue()) {
            SeedQueue.ping();
        }
    }

    /**
     * 1.7.10: Atum's world creation sets the screen to null, which must not happen from the SeedQueue thread
     * (1.8.9 SeedQueue uses Atum's AtumCreateWorldScreen, which doesn't).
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

    /**
     * 1.7.10: when leaving a world, vanilla asks the server to stop and then immediately closes every open region file,
     * while the stopping server may still be saving chunks ("java.io.IOException: Stream Closed").
     * A stopping integrated server closes the region files itself after waiting for the IO thread
     * ({@code ServerWorld#close}), so this is skipped while SeedQueue is active.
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

    @ModifyExpressionValue(
            method = "runGameLoop",
            at = {
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/option/GameOptions;debugEnabled:Z",
                            opcode = Opcodes.GETFIELD
                    ),
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/option/GameOptions;debugProfilerEnabled:Z",
                            opcode = Opcodes.GETFIELD
                    )
            }
    )
    private boolean showDebugMenuOnWall(boolean enabled) {
        return enabled || (SeedQueue.isOnWall() && SeedQueue.config.showDebugMenu);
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

    @Inject(
            method = "runGameLoop",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;method_6648()V",
                    shift = At.Shift.AFTER
            )
    )
    private void finishRenderingWall(CallbackInfo ci) {
        if (SeedQueue.isOnWall()) {
            SeedQueueWallScreen wall = (SeedQueueWallScreen) this.currentScreen;
            wall.joinScheduledInstance();
            wall.populateResetCooldowns();
            wall.tickBenchmark();
        }
    }

    /**
     * 1.7.10: Atum has no stop method to hook (1.8.9 SeedQueue stops in Atum#stopRunning),
     * SeedQueue stops once Atum is no longer running.
     */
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

    @Inject(
            method = "initializeGame",
            at = @At("TAIL")
    )
    private void logSystemInformation(CallbackInfo ci) {
        SeedQueueSystemInfo.logSystemInformation();
    }

    @Inject(
            method = "stop",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;connect(Lnet/minecraft/client/world/ClientWorld;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void shutdownQueue(CallbackInfo ci) {
        SeedQueue.stop();
    }

    @Inject(
            method = "printCrashReport",
            at = @At("HEAD")
    )
    private void shutdownQueueOnCrash(CallbackInfo ci) {
        // don't try to stop SeedQueue if Minecraft crashes before the client is initialized
        if (MinecraftClient.getInstance() != null && MinecraftClient.getInstance().method_6640()) {
            SeedQueue.stop();
        }
    }
}
