package me.contaria.seedqueue.mixin.server.sync;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.biome.MesaBiome;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Random;

/**
 * Mesa biomes lazily build their clay bands and noise generators and cache them keyed on the world seed, in fields of the
 * biome singleton. Two worlds with different seeds generating mesa terrain at once would read half-rebuilt state.
 * Same problem as SeedQueue's 1.16 BiomeMixin for surface builders with {@code initSeed}.
 */
@Mixin(MesaBiome.class)
public abstract class MesaBiomeMixin {

    @WrapMethod(method = "method_6420")
    private void synchronizeSurfaceGeneration(World world, Random random, Block[] blocks, byte[] metadata, int x, int z, double noise, Operation<Void> original) {
        synchronized (this) {
            original.call(world, random, blocks, metadata, x, z, noise);
        }
    }
}
