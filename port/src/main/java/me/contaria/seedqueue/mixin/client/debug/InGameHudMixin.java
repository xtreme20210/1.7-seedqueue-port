package me.contaria.seedqueue.mixin.client.debug;

import me.contaria.seedqueue.SeedQueue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.util.Window;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * 1.8.9 SeedQueue adds its debug text to DebugHud#getRightText. 1.7.10 has no DebugHud, F3 is drawn in
 * InGameHud#method_979 (render), so the lines are drawn below "Allocated memory" on the right.
 */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin extends DrawableHelper {

    @Shadow
    @Final
    private MinecraftClient client;

    @Inject(
            method = "method_979",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/hud/InGameHud;drawWithShadow(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;III)V",
                    ordinal = 1,
                    shift = At.Shift.AFTER
            )
    )
    private void addSeedQueueDebugText(CallbackInfo ci) {
        if (!SeedQueue.isActive()) {
            return;
        }
        int width = new Window(this.client, this.client.width, this.client.height).getWidth();
        List<String> debugText = SeedQueue.getDebugText();
        for (int i = 0; i < debugText.size(); i++) {
            String text = debugText.get(i);
            this.drawWithShadow(this.client.textRenderer, text, width - this.client.textRenderer.getStringWidth(text) - 2, 22 + i * 10, 14737632);
        }
    }
}
