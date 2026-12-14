package me.contaria.seedqueue.mixin.server.synchronization.block;

import net.minecraft.block.FlowingFluidBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FlowingFluidBlock.class)
public abstract class FlowingFluidBlockMixin {
    @Unique
    private final ThreadLocal<Integer> threadedNeighbourSourceBlocks = ThreadLocal.withInitial(() -> 0);
    /**
     * 1.7.10: the flow direction scratch arrays (1.8 calculates them locally).
     */
    @Unique
    private final ThreadLocal<boolean[]> threadedOptimalFlowDirections = ThreadLocal.withInitial(() -> new boolean[4]);
    @Unique
    private final ThreadLocal<int[]> threadedFlowCost = ThreadLocal.withInitial(() -> new int[4]);

    // adding this constructor fixes a weird mixin bug
    // with merging the field initializers
    public FlowingFluidBlockMixin() {
    }

    @Redirect(
            method = {
                    "onTick",
                    "method_337"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;neighborSourceBlocks:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedNeighbourSourceBlocks(FlowingFluidBlock block, int neighborSourceBlocks) {
        this.threadedNeighbourSourceBlocks.set(neighborSourceBlocks);
    }

    @Redirect(
            method = {
                    "onTick",
                    "method_337"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;neighborSourceBlocks:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedNeighbourSourceBlocks(FlowingFluidBlock block) {
        return this.threadedNeighbourSourceBlocks.get();
    }

    @Redirect(
            method = "method_340",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;field_291:[I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int[] getThreadedFlowCost(FlowingFluidBlock block) {
        return this.threadedFlowCost.get();
    }

    @Redirect(
            method = "method_340",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FlowingFluidBlock;field_290:[Z",
                    opcode = Opcodes.GETFIELD
            )
    )
    private boolean[] getThreadedOptimalFlowDirections(FlowingFluidBlock block) {
        return this.threadedOptimalFlowDirections.get();
    }
}
