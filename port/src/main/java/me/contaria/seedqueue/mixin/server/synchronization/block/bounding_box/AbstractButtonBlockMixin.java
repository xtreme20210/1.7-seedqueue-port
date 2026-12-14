package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.AbstractButtonBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractButtonBlock.class)
public abstract class AbstractButtonBlockMixin extends BlockMixin {

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxY(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[4];
    }

    @Redirect(
            method = "method_4163",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/AbstractButtonBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(AbstractButtonBlock block) {
        return this.getThreadedBoundingBox()[5];
    }
}
