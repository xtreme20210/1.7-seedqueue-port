package me.contaria.seedqueue.mixin.client;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.gui.config.ButtonWidgetCallback;
import me.contaria.seedqueue.gui.config.CallbackButtonWidget;
import me.contaria.seedqueue.gui.config.SeedQueueKeybindingsScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.options.ControlsOptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7.10: 1.8.9 SeedQueue opens its key bindings screen from its SpeedrunAPI config screen. SpeedrunAPI has no 1.7.10
 * version, so the button is added to the free slot next to the options at the top of the Controls screen.
 */
@Mixin(ControlsOptionsScreen.class)
public abstract class ControlsOptionsScreenMixin extends Screen {

    @Inject(
            method = "init",
            at = @At("TAIL")
    )
    @SuppressWarnings("unchecked")
    private void addSeedQueueKeybindingsButton(CallbackInfo ci) {
        this.buttons.add(new CallbackButtonWidget(this.width / 2 - 155 + 160, 18 + 24, 150, 20, I18n.translate("seedqueue.menu.keys.configure"),
                button -> this.client.setScreen(new SeedQueueKeybindingsScreen(this, SeedQueue.config.keyBindings))));
    }

    @Inject(
            method = "buttonClicked",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pressCallbackButtons(ButtonWidget button, CallbackInfo ci) {
        if (button instanceof ButtonWidgetCallback) {
            ((ButtonWidgetCallback) button).onPress();
            ci.cancel();
        }
    }
}
