package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.interfaces.SQBiome;
import net.minecraft.block.Block;
import net.minecraft.world.biome.TaigaBiome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Writes the surface blocks this surface builder chooses per column to the current thread's copy, see {@link BiomeMixin}.
 */
@Mixin(TaigaBiome.class)
public abstract class TaigaBiomeMixin {

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/TaigaBiome;field_7204:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 3
    )
    private void setThreadTopBlock(TaigaBiome biome, Block block) {
        ((SQBiome) biome).seedQueue$setTopBlock(block);
    }

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/TaigaBiome;field_7205:I",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 3
    )
    private void setThreadTopMeta(TaigaBiome biome, int meta) {
        ((SQBiome) biome).seedQueue$setTopMeta(meta);
    }

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/TaigaBiome;field_7206:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 1
    )
    private void setThreadBaseBlock(TaigaBiome biome, Block block) {
        ((SQBiome) biome).seedQueue$setBaseBlock(block);
    }
}
