package me.contaria.seedqueue.mixin.server.synchronization;

import net.minecraft.util.RandomVectorGenerator;
import net.minecraft.util.math.Vec3d;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.7.10: the static vector is reused and mutated in place (1.8.9 SeedQueue redirects the PUTSTATIC that replaces it),
 * so every thread gets its own vector instead.
 */
@Mixin(RandomVectorGenerator.class)
public abstract class RandomVectorGeneratorMixin {
    @Unique
    private static final ThreadLocal<Vec3d> threadedVec3d = ThreadLocal.withInitial(() -> Vec3d.of(0.0, 0.0, 0.0));

    @Redirect(
            method = {
                    "method_2800",
                    "method_2801"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/util/RandomVectorGenerator;field_3660:Lnet/minecraft/util/math/Vec3d;",
                    opcode = Opcodes.GETSTATIC
            )
    )
    private static Vec3d getThreadedVec3d() {
        return threadedVec3d.get();
    }
}
