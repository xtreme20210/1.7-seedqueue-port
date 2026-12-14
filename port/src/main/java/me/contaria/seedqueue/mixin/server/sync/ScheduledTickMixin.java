package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.sync.SeedQueueSync;
import net.minecraft.util.ScheduledTick;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The tick id comes from a non-atomic static counter. Duplicate ids across threads make the TreeSet and HashSet of
 * pending ticks in {@code ServerWorld} disagree, which crashes with "TickNextTick list out of synch".
 */
@Mixin(ScheduledTick.class)
public abstract class ScheduledTickMixin {

    @Shadow
    private long id;

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/util/ScheduledTick;id:J",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void atomicIdCounter(ScheduledTick tick, long id) {
        this.id = SeedQueueSync.SCHEDULED_TICK_ID.incrementAndGet();
    }
}
