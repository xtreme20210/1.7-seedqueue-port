package me.contaria.seedqueue.mixin.server.sync;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.structure.StrongholdStructure;
import net.minecraft.world.gen.GeneratorConfig;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Building a stronghold layout uses static state in {@code StrongholdPieces} (the remaining piece list, forced next piece
 * and total weight), so concurrent layouts would corrupt each other.
 *
 * @see StructureFeatureMixin
 */
@Mixin(StrongholdStructure.class)
public abstract class StrongholdStructureMixin {

    @WrapMethod(method = "getGeneratorConfig")
    private GeneratorConfig synchronizeStrongholdLayout(int chunkX, int chunkZ, Operation<GeneratorConfig> original) {
        synchronized (SeedQueueSync.STRONGHOLD_LOCK) {
            return original.call(chunkX, chunkZ);
        }
    }
}
