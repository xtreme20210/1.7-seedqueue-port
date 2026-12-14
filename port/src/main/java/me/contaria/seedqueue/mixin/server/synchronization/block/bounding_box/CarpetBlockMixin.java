package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.CarpetBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// 1.7.10 only, 1.8 carpets have a fixed collision box
@Mixin(CarpetBlock.class)
public abstract class CarpetBlockMixin extends BlockMixin {

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/CarpetBlock;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(CarpetBlock block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/CarpetBlock;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(CarpetBlock block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/CarpetBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(CarpetBlock block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/CarpetBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(CarpetBlock block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/CarpetBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(CarpetBlock block) {
        return this.getThreadedBoundingBox()[5];
    }
}
