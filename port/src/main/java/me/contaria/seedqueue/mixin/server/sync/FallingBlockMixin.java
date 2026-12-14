package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.block.FallingBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * @see InstantFallGeneratorsMixin
 */
@Mixin(FallingBlock.class)
public abstract class FallingBlockMixin {

    @Redirect(
            method = "method_6483",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FallingBlock;instantFall:Z",
                    opcode = Opcodes.GETSTATIC
            )
    )
    private boolean threadLocalInstantFall() {
        return SeedQueueSync.INSTANT_FALL.get();
    }
}
