package me.contaria.seedqueue.mixin.server.sync;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.structure.StrongholdStructure;
import net.minecraft.structure.StructureFeature;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.World;
import net.minecraft.world.gen.GeneratorConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Random;

/**
 * Placing stronghold pieces uses a static block randomizer in {@code StrongholdPieces} (stone brick variants).
 *
 * @see StrongholdStructureMixin
 */
@Mixin(StructureFeature.class)
public abstract class StructureFeatureMixin {

    @WrapOperation(
            method = "method_48",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/gen/GeneratorConfig;generateStructure(Lnet/minecraft/world/World;Ljava/util/Random;Lnet/minecraft/util/math/BlockBox;)V"
            )
    )
    private void synchronizeStrongholdGeneration(GeneratorConfig start, World world, Random random, BlockBox box, Operation<Void> original) {
        if (!((Object) this instanceof StrongholdStructure)) {
            original.call(start, world, random, box);
            return;
        }
        synchronized (SeedQueueSync.STRONGHOLD_LOCK) {
            original.call(start, world, random, box);
        }
    }
}
