package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.SnowLayerBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SnowLayerBlock.class)
public abstract class SnowLayerBlockMixin extends BlockMixin {

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/SnowLayerBlock;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(SnowLayerBlock block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/SnowLayerBlock;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(SnowLayerBlock block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/SnowLayerBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(SnowLayerBlock block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/SnowLayerBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(SnowLayerBlock block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/SnowLayerBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(SnowLayerBlock block) {
        return this.getThreadedBoundingBox()[5];
    }
}
