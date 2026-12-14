package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.LilyPadBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LilyPadBlock.class)
public abstract class LilyPadBlockMixin extends BlockMixin {

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxY(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[4];
    }

    @Redirect(
            method = "getBoundingBox",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/LilyPadBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(LilyPadBlock block) {
        return this.getThreadedBoundingBox()[5];
    }
}
