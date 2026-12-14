package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.StemBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// 1.7.10: setBoundingBox (setBlockBoundsBasedOnState) is onRender
@Mixin(StemBlock.class)
public abstract class StemBlockMixin extends BlockMixin {
    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/StemBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedMaxY(StemBlock block, double value) {
        this.setThreadedBoundingBoxValue(4, value);
    }

    @Redirect(
            method = "onRender",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/StemBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxY(StemBlock block) {
        return this.getThreadedBoundingBox()[4];
    }
}
