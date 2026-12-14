package me.contaria.seedqueue.mixin.server.sync;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.EndChunkGenerator;
import net.minecraft.world.chunk.FlatChunkGenerator;
import net.minecraft.world.chunk.SurfaceChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Random;

/**
 * Serializes {@link Biome#decorate}, see {@link SeedQueueSync#DECORATION_LOCK}.
 * Without this, two worlds decorating the same biome at once crash with "Already decorating!!".
 */
@Mixin({SurfaceChunkGenerator.class, EndChunkGenerator.class, FlatChunkGenerator.class})
public abstract class DecorationGeneratorsMixin {

    @WrapOperation(
            method = "decorateChunk",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/biome/Biome;decorate(Lnet/minecraft/world/World;Ljava/util/Random;II)V"
            )
    )
    private void synchronizeDecoration(Biome biome, World world, Random random, int x, int z, Operation<Void> original) {
        synchronized (SeedQueueSync.DECORATION_LOCK) {
            original.call(biome, world, random, x, z);
        }
    }
}
