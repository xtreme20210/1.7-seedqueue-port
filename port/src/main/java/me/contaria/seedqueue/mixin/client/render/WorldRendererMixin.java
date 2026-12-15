package me.contaria.seedqueue.mixin.client.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.interfaces.SQWorldRenderer;
import me.contaria.seedqueue.mixin.accessor.BufferBuilderAccessor;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin implements SQWorldRenderer {
    @Shadow
    private BufferBuilder[] field_1913;

    @Unique
    private int cameraChunkX = Integer.MIN_VALUE;
    @Unique
    private int cameraChunkY = Integer.MIN_VALUE;
    @Unique
    private int cameraChunkZ = Integer.MIN_VALUE;
    @Unique
    private double cameraX;
    @Unique
    private double cameraY;
    @Unique
    private double cameraZ;

    @Shadow
    protected abstract void method_1383(int i, int j, int k);

    // adding this constructor fixes a weird mixin bug
    // with merging the field initializers
    public WorldRendererMixin() {
    }

    /**
     * 1.8.9 modifies the view distance passed to BuiltChunkStorage in WorldRenderer#reload.
     * 1.7.10 reads the view distance in reload and checks it every frame in method_1374 (sortAndRender),
     * reloading when it changed, so both reads are modified.
     */
    @ModifyExpressionValue(
            method = {
                    "reload",
                    "method_1374"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/option/GameOptions;viewDistance:I",
                    opcode = Opcodes.GETFIELD
            ),
            require = 2
    )
    private int modifyViewDistance(int viewDistance) {
        if (SeedQueue.isOnWall()) {
            return SeedQueue.config.previewChunkDistance;
        }
        return viewDistance;
    }

    @Inject(
            method = "reload",
            at = @At("HEAD")
    )
    private void resetCameraPosition(CallbackInfo ci) {
        this.cameraChunkX = this.cameraChunkY = this.cameraChunkZ = Integer.MIN_VALUE;
    }

    @Override
    public void seedQueue$updateCameraPosition(LivingEntity entity) {
        double x = entity.x - this.cameraX;
        double y = entity.y - this.cameraY;
        double z = entity.z - this.cameraZ;
        if (this.field_1913 == null) {
            return;
        }
        if (this.cameraChunkX != entity.chunkX || this.cameraChunkY != entity.chunkY || this.cameraChunkZ != entity.chunkZ || x * x + y * y + z * z > 16.0) {
            this.cameraX = entity.x;
            this.cameraY = entity.y;
            this.cameraZ = entity.z;
            this.cameraChunkX = entity.chunkX;
            this.cameraChunkY = entity.chunkY;
            this.cameraChunkZ = entity.chunkZ;
            this.method_1383(MathHelper.floor(entity.x), MathHelper.floor(entity.y), MathHelper.floor(entity.z));
        }
    }

    @Override
    public int seedQueue$getCompletedChunkCount() {
        if (this.field_1913 == null) {
            return 0;
        }
        int count = 0;
        for (BufferBuilder chunk : this.field_1913) {
            // "building" is a bad mapping and actually means "isInitialized", field_1791 is "skipRenderPass"
            if (((BufferBuilderAccessor) chunk).seedQueue$isBuilt() && !(chunk.field_1791[0] && chunk.field_1791[1])) {
                count++;
            }
        }
        return count;
    }
}
