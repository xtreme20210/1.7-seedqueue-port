package me.contaria.seedqueue.mixin.server.synchronization.structure;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.structure.class_6;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Random;

/**
 * 1.7.10 only (1.8.9 SeedQueue has no equivalent): the jungle temple piece (class_6) builds its walls with a static
 * block randomizer (field_13) that stores the chosen block in a field. Two jungle temples generating at the same time
 * could swap cobblestone and mossy cobblestone, so generating a jungle temple piece is synchronized.
 */
@Mixin(class_6.class)
public abstract class JungleTemplePieceMixin {
    @WrapMethod(
            method = "generate"
    )
    private boolean synchronizeStaticRandomizer(World world, Random random, BlockBox boundingBox, Operation<Boolean> original) {
        synchronized (class_6.class) {
            return original.call(world, random, boundingBox);
        }
    }
}
