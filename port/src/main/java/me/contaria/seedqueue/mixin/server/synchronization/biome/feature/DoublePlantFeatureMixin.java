package me.contaria.seedqueue.mixin.server.synchronization.biome.feature;

import net.minecraft.world.gen.feature.DoublePlantFeature;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.7.10 only (1.8.9 SeedQueue has no equivalent): forests and plains share one static Biome.DOUBLE_PLANT_FEATURE
 * and set its plant type (field_7523, method_6550) right before using it.
 */
@Mixin(DoublePlantFeature.class)
public abstract class DoublePlantFeatureMixin {
    @Unique
    private final ThreadLocal<Integer> threadedType = ThreadLocal.withInitial(() -> 0);

    @Redirect(
            method = "method_6550",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/gen/feature/DoublePlantFeature;field_7523:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedType(DoublePlantFeature feature, int type) {
        this.threadedType.set(type);
    }

    @Redirect(
            method = "method_4028",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/gen/feature/DoublePlantFeature;field_7523:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedType(DoublePlantFeature feature) {
        return this.threadedType.get();
    }
}
