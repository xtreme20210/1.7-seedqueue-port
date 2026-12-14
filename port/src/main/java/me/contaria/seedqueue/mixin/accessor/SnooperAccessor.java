package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.util.snooper.Snooper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Timer;

@Mixin(Snooper.class)
public interface SnooperAccessor {
    @Accessor("timer")
    Timer seedQueue$getTimer();
}
