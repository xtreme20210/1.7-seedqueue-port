package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.TripwireBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TripwireBlock.class)
public abstract class TripwireBlockMixin extends BlockMixin {

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(TripwireBlock block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(TripwireBlock block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(TripwireBlock block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(TripwireBlock block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMaxY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxY(TripwireBlock block) {
        return this.getThreadedBoundingBox()[4];
    }

    @Redirect(
            method = "method_502",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/TripwireBlock;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(TripwireBlock block) {
        return this.getThreadedBoundingBox()[5];
    }
}
