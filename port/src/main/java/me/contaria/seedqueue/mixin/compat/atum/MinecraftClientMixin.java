package me.contaria.seedqueue.mixin.compat.atum;

import com.bawnorton.mixinsquared.TargetHandler;
import me.contaria.seedqueue.SeedQueue;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftClient.class, priority = 1500)
public abstract class MinecraftClientMixin {

    /**
     * Atum sets its hotkey state to PRE_WORLDGEN at the start of {@code startIntegratedServer}. The reset hotkey does
     * nothing in that state, so queued world creation would disable the hotkey while the player is in a world.
     */
    @Dynamic
    @TargetHandler(
            mixin = "me.voidxwalker.autoreset.mixin.hotkey.MinecraftClientMixin",
            name = "atum_trackPreWorldGen"
    )
    @Inject(
            method = "@MixinSquared:Handler",
            at = @At("HEAD"),
            cancellable = true
    )
    private void doNotTrackQueuedWorldGen(CallbackInfo ci, CallbackInfo ci2) {
        if (SeedQueue.inQueue()) {
            ci2.cancel();
        }
    }

    /**
     * The Wall Screen has its own reset keys. Atum's hotkey would leave the wall for the title screen.
     */
    @Dynamic
    @TargetHandler(
            mixin = "me.voidxwalker.autoreset.mixin.hotkey.MinecraftClientMixin",
            name = "atum_tick"
    )
    @Inject(
            method = "@MixinSquared:Handler",
            at = @At("HEAD"),
            cancellable = true
    )
    private void doNotActivateAtumHotKeyOnWall(CallbackInfo ci, CallbackInfo ci2) {
        if (SeedQueue.isOnWall()) {
            Atum.hotkeyPressed = false;
            ci2.cancel();
        }
    }
}
