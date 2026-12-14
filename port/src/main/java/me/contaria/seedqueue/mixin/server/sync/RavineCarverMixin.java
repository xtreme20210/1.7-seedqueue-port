package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.interfaces.SQBiome;
import net.minecraft.block.Block;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.carver.RavineCarver;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reads the top block from the current thread's copy when the carver opens up the surface, see {@link BiomeMixin}.
 */
@Mixin(RavineCarver.class)
public abstract class RavineCarverMixin {

    @Redirect(
            method = "method_3996",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7204:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private Block getThreadTopBlock(Biome biome) {
        return ((SQBiome) biome).seedQueue$getTopBlock();
    }
}
