package me.contaria.seedqueue.mixin.included.worldpreview.client.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.contaria.seedqueue.worldpreview.WorldPreview;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.7.10 only reads the held item in renderArmHoldingItem (1.8.9 also in renderMap, applyEatOrDrinkTransformation
 * and applyBowTransformation, which 1.7.10 doesn't have).
 */
@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {

    @ModifyExpressionValue(
            method = "renderArmHoldingItem",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/render/item/HeldItemRenderer;mainHand:Lnet/minecraft/item/ItemStack;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private ItemStack modifyMainHand(ItemStack mainHand) {
        if (WorldPreview.renderingPreview) {
            return WorldPreview.properties.player.getMainHandStack();
        }
        return mainHand;
    }

    @ModifyExpressionValue(
            method = "renderArmHoldingItem",
            at = {
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/item/HeldItemRenderer;equipProgress:F",
                            opcode = Opcodes.GETFIELD
                    ),
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/render/item/HeldItemRenderer;lastEquipProgress:F",
                            opcode = Opcodes.GETFIELD
                    ),
            }
    )
    private float modifyEquipProgress(float equipProgress) {
        if (WorldPreview.renderingPreview) {
            return 1.0f;
        }
        return equipProgress;
    }
}
