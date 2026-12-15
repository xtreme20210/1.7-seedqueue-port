package me.contaria.seedqueue.mixin.included.worldpreview.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.contaria.seedqueue.worldpreview.WorldPreview;
import me.contaria.seedqueue.worldpreview.WorldPreviewProperties;
import me.contaria.seedqueue.worldpreview.interfaces.WPMinecraftServer;
import me.contaria.seedqueue.worldpreview.interfaces.WPServerChunkProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Random;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements SQMinecraftServer, WPMinecraftServer {
    @Shadow
    public ServerWorld[] worlds;

    @Unique
    @Nullable
    private volatile BlockPos previewSpawnPos;
    @Unique
    private int previewPerspective;

    @WrapOperation(
            method = "prepareWorlds",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/world/ServerWorld;getWorldSpawnPos()Lnet/minecraft/util/math/BlockPos;"
            )
    )
    private BlockPos configureWorldPreview(ServerWorld world, Operation<BlockPos> original) {
        if (this.shouldConfigurePreview()) {
            this.previewSpawnPos = this.calculatePreviewSpawnPos(world);
            // 1.8.9 takes the perspective from StandardSettings, which has no 1.7.10 version
            this.previewPerspective = 0;
            if (this.shouldGenerateFakePreview()) {
                // 1.7.10 addition: the loading progress shown on the Wall counts the chunks of the smaller area
                int distance = SeedQueue.config.previewChunkDistance;
                this.seedQueue$getEntry().setSpawnAreaChunks((distance * 2 + 1) * (distance + 2));
                return this.previewSpawnPos;
            }
        }
        return original.call(world);
    }

    @ModifyConstant(
            method = "prepareWorlds",
            constant = @Constant(
                    intValue = -192,
                    ordinal = 0
            )
    )
    private int reduceChunksNegativeX(int constant) {
        if (this.shouldGenerateFakePreview()) {
            return -SeedQueue.config.previewChunkDistance * 16;
        }
        return constant;
    }

    @ModifyConstant(
            method = "prepareWorlds",
            constant = @Constant(
                    intValue = -192,
                    ordinal = 1
            )
    )
    private int reduceChunksNegativeZ(int constant) {
        if (this.shouldGenerateFakePreview()) {
            if (this.previewPerspective != 2) {
                return -16;
            }
            return -SeedQueue.config.previewChunkDistance * 16;
        }
        return constant;
    }

    @ModifyConstant(
            method = "prepareWorlds",
            constant = @Constant(
                    intValue = 192,
                    ordinal = 1
            )
    )
    private int reduceChunksPositiveX(int constant) {
        if (this.shouldGenerateFakePreview()) {
            return SeedQueue.config.previewChunkDistance * 16;
        }
        return constant;
    }

    @ModifyConstant(
            method = "prepareWorlds",
            constant = @Constant(
                    intValue = 192,
                    ordinal = 2
            )
    )
    private int reduceChunksPositiveZ(int constant) {
        if (this.shouldGenerateFakePreview()) {
            if (this.previewPerspective == 2) {
                return 16;
            }
            return SeedQueue.config.previewChunkDistance * 16;
        }
        return constant;
    }

    @Inject(
            method = "prepareWorlds",
            at = @At("TAIL")
    )
    private void sendWorldPreviewData(CallbackInfo ci) {
        if (this.shouldConfigurePreview()) {
            ServerWorld world = this.worlds[0];
            WorldPreviewProperties properties = WorldPreview.configure(world, this.previewPerspective);
            ((WPServerChunkProvider) world.chunkCache).worldpreview$sendData(properties);
            this.seedQueue$getEntry().setPreviewProperties(properties);
        }
    }

    @Unique
    private boolean shouldConfigurePreview() {
        return SeedQueue.config.shouldUseWall() && this.seedQueue$inQueue() && !this.seedQueue$getEntry().isLocked();
    }

    @Unique
    private boolean shouldGenerateFakePreview() {
        return this.shouldConfigurePreview() && SeedQueue.config.generateFakePreview;
    }

    @Override
    public void worldpreview$setPreviewSpawnPos(BlockPos pos) {
        this.previewSpawnPos = pos;
    }

    /**
     * See ServerPlayerEntity#<init>, 1.7.10 has no world border.
     */
    @Unique
    private BlockPos calculatePreviewSpawnPos(ServerWorld world) {
        Random random = new Random();
        BlockPos spawnPos = world.getWorldSpawnPos();
        int radius = Math.max(5, ((MinecraftServer) (Object) this).getSpawnProtectionRadius() - 6);
        return new BlockPos(spawnPos.x + random.nextInt(radius * 2) - radius, spawnPos.y, spawnPos.z + random.nextInt(radius * 2) - radius);
    }

    @Override
    public BlockPos worldpreview$getPreviewSpawnPos() {
        return this.previewSpawnPos;
    }

    @Override
    public void worldpreview$clearPreviewSpawnPos() {
        this.previewSpawnPos = null;
    }
}
