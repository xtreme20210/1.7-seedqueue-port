package me.contaria.seedqueue.mixin.server.synchronization.biome.decorator;

import me.contaria.seedqueue.interfaces.SQBiomeDecorator;
import net.minecraft.world.biome.BiomeDecorator;
import net.minecraft.world.biome.PlainsBiome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.7.10 only (1.8.9 SeedQueue has no equivalent): plains pick their flower and grass counts per chunk from a noise
 * value and write them into their shared decorator before decorating, see BiomeDecoratorMixin.
 */
@Mixin(PlainsBiome.class)
public abstract class PlainsBiomeMixin {
    @Redirect(
            method = "decorate",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;flowersPerChunk:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedFlowersPerChunk(BiomeDecorator decorator, int flowersPerChunk) {
        ((SQBiomeDecorator) decorator).seedQueue$setThreadedFlowersPerChunk(flowersPerChunk);
    }

    @Redirect(
            method = "decorate",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;grassPerChunk:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedGrassPerChunk(BiomeDecorator decorator, int grassPerChunk) {
        ((SQBiomeDecorator) decorator).seedQueue$setThreadedGrassPerChunk(grassPerChunk);
    }
}
