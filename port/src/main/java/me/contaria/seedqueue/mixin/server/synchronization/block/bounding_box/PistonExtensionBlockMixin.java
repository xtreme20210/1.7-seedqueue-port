package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.PistonExtensionBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// 1.7.10: setBoundingBox (setBlockBoundsBasedOnState) is onRender
@Mixin(PistonExtensionBlock.class)
public abstract class PistonExtensionBlockMixin extends BlockMixin {

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMinX:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMinX(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(0, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMinY:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMinY(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(1, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMinZ(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(2, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMaxX(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(3, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMaxY(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(4, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/PistonExtensionBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMaxZ(PistonExtensionBlock block, double value) {
        this.setThreadedBoundingBoxValue(5, value);
    }
}
