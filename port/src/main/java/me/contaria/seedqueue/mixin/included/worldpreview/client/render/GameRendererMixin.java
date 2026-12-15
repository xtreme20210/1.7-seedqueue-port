package me.contaria.seedqueue.mixin.included.worldpreview.client.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.contaria.seedqueue.worldpreview.WorldPreview;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.util.math.MathHelper;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    private MinecraftClient client;

    @ModifyExpressionValue(
            method = "getFov",
            at = {
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/GameRenderer;lastMovementFovMultiplier:F",
                            opcode = Opcodes.GETFIELD
                    ),
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/GameRenderer;movementFovMultiplier:F",
                            opcode = Opcodes.GETFIELD
                    )
            },
            require = 2
    )
    private float modifyMovementFovMultiplier(float movementFovMultiplier) {
        if (WorldPreview.renderingPreview) {
            return Math.min(Math.max(WorldPreview.properties.player.method_1305(), 0.1f), 1.5f);
        }
        return movementFovMultiplier;
    }

    @ModifyExpressionValue(
            method = "updateFog",
            at = {
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/GameRenderer;fogColor:F",
                            opcode = Opcodes.GETFIELD
                    ),
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/GameRenderer;prevFogColor:F",
                            opcode = Opcodes.GETFIELD
                    )
            }
    )
    private float modifyFogColor(float fogColor) {
        if (WorldPreview.renderingPreview) {
            // see GameRenderer#tick, 1.7.10 divides the view distance by 16 instead of 32
            float brightness = this.client.world.method_3780(MathHelper.floor(this.client.field_6279.x), MathHelper.floor(this.client.field_6279.y), MathHelper.floor(this.client.field_6279.z));
            float chunkDistance = this.client.options.viewDistance / 16.0F;
            return brightness * (1.0F - chunkDistance) + chunkDistance;
        }
        return fogColor;
    }
}
