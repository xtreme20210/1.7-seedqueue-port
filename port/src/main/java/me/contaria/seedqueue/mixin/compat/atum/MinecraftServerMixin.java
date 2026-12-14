package me.contaria.seedqueue.mixin.compat.atum;

import com.bawnorton.mixinsquared.TargetHandler;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, priority = 1500)
public abstract class MinecraftServerMixin {

    /**
     * Atum sets its hotkey state to WORLD_GEN when a server starts generating spawn chunks. The reset hotkey does
     * nothing in that state, so background world generation would disable the hotkey while the player is in a world.
     */
    @Dynamic
    @TargetHandler(
            mixin = "me.voidxwalker.autoreset.mixin.hotkey.MinecraftServerMixin",
            name = "trackWorldGenStart"
    )
    @Inject(
            method = "@MixinSquared:Handler",
            at = @At("HEAD"),
            cancellable = true
    )
    private void doNotTrackQueuedWorldGen(CallbackInfo ci, CallbackInfo ci2) {
        if (((SQMinecraftServer) this).seedQueue$inQueue()) {
            ci2.cancel();
        }
    }
}
