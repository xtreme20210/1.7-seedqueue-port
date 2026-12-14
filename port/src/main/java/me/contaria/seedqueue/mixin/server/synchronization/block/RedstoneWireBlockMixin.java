package me.contaria.seedqueue.mixin.server.synchronization.block;

import net.minecraft.block.RedstoneWireBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.HashSet;
import java.util.Set;

/**
 * Also runs during world generation in 1.7.10: jungle temples place redstone wire, which updates its neighbors.
 */
@Mixin(RedstoneWireBlock.class)
public abstract class RedstoneWireBlockMixin {
    /**
     * Starts as true like the vanilla field (1.8.9 SeedQueue starts it as false, which makes wires on threads that have
     * never updated a wire report no power).
     */
    @Unique
    private final ThreadLocal<Boolean> threadedWireGivesPower = ThreadLocal.withInitial(() -> true);
    @Unique
    private final ThreadLocal<Set<Object>> threadedAffectedNeighbors = ThreadLocal.withInitial(HashSet::new);

    // adding this constructor fixes a weird mixin bug
    // with merging the field initializers
    public RedstoneWireBlockMixin() {
    }

    // 1.7.10: update(World, BlockPos, BlockPos, BlockState) is method_371
    @Redirect(
            method = "method_371",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/RedstoneWireBlock;wiresGivePower:Z",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setWiresGivePower(RedstoneWireBlock block, boolean wiresGivePower) {
        this.threadedWireGivesPower.set(wiresGivePower);
    }

    @Redirect(
            method = {
                    "getStrongRedstonePower",
                    "getWeakRedstonePower",
                    "emitsRedstonePower"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/RedstoneWireBlock;wiresGivePower:Z",
                    opcode = Opcodes.GETFIELD
            )
    )
    private boolean getThreadedWireGivesPower(RedstoneWireBlock block) {
        return this.threadedWireGivesPower.get();
    }

    // 1.7.10: update(World, BlockPos, BlockState) is method_375
    @Redirect(
            method = {
                    "method_375",
                    "method_371"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/RedstoneWireBlock;affectedNeighbors:Ljava/util/Set;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private Set<Object> getThreadedAffectedNeighbors(RedstoneWireBlock block) {
        return this.threadedAffectedNeighbors.get();
    }
}
