package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.block.FlowingFluidBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@link FlowingFluidBlock} keeps scratch state for flow calculations in fields of the block singletons
 * (shared by every world). Liquids update during population (springs tick immediately) and in the played world,
 * so concurrent updates would corrupt each other's flow directions. The fields are replaced with thread-local scratch state.
 */
@Mixin(FlowingFluidBlock.class)
public abstract class FlowingFluidBlockMixin {

    @Redirect(
            method = {"onTick", "method_337"},
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;neighborSourceBlocks:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int threadLocalNeighborSourceBlocks(FlowingFluidBlock block) {
        return SeedQueueSync.FLUID_SCRATCH.get().neighborSourceBlocks;
    }

    @Redirect(
            method = {"onTick", "method_337"},
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;neighborSourceBlocks:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void threadLocalNeighborSourceBlocks(FlowingFluidBlock block, int value) {
        SeedQueueSync.FLUID_SCRATCH.get().neighborSourceBlocks = value;
    }

    @Redirect(
            method = "method_340",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;field_291:[I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int[] threadLocalFlowCost(FlowingFluidBlock block) {
        return SeedQueueSync.FLUID_SCRATCH.get().flowCost;
    }

    @Redirect(
            method = "method_340",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;field_290:[Z",
                    opcode = Opcodes.GETFIELD
            )
    )
    private boolean[] threadLocalOptimalFlowDirections(FlowingFluidBlock block) {
        return SeedQueueSync.FLUID_SCRATCH.get().optimalFlowDirections;
    }
}
