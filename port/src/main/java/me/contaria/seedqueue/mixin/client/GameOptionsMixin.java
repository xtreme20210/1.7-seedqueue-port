package me.contaria.seedqueue.mixin.client;

import me.contaria.seedqueue.keybindings.SeedQueueKeyBindings;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {

    @Mutable
    @Shadow
    public KeyBinding[] allKeys;

    /**
     * Registered before options.txt is read so the Wall key bindings are loaded with the vanilla ones
     * (mod initializers run after the options have already been loaded in 1.7.10).
     */
    @Inject(
            method = "load()V",
            at = @At("HEAD")
    )
    private void registerWallKeyBindings(CallbackInfo ci) {
        this.allKeys = SeedQueueKeyBindings.register(this.allKeys);
    }
}
