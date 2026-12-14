package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.block.FallingBlock;
import net.minecraft.world.chunk.EndChunkGenerator;
import net.minecraft.world.chunk.NetherChunkGenerator;
import net.minecraft.world.chunk.SurfaceChunkGenerator;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@link FallingBlock#instantFall} is toggled on and off around population. It is static, so one server thread could
 * turn it off while another is populating (spawning falling block entities during generation), or leave it on while
 * the played world's sand and gravel update (making them drop instantly). It is replaced with a thread-local.
 *
 * @see FallingBlockMixin
 * @see DragonEggBlockMixin
 */
@Mixin({SurfaceChunkGenerator.class, NetherChunkGenerator.class, EndChunkGenerator.class})
public abstract class InstantFallGeneratorsMixin {

    @Redirect(
            method = "decorateChunk",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/FallingBlock;instantFall:Z",
                    opcode = Opcodes.PUTSTATIC
            ),
            require = 2
    )
    private void threadLocalInstantFall(boolean value) {
        SeedQueueSync.INSTANT_FALL.set(value);
    }
}
