package me.contaria.seedqueue.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import me.contaria.seedqueue.SeedQueue;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin {

    /**
     * LWJGL's keyboard state is global, the SeedQueue thread must not touch it.
     */
    @WrapWithCondition(
            method = "init()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/input/Keyboard;enableRepeatEvents(Z)V",
                    remap = false
            )
    )
    private boolean doNotEnableRepeatEventsInQueue(boolean repeatEvents) {
        return !SeedQueue.inQueue();
    }
}
