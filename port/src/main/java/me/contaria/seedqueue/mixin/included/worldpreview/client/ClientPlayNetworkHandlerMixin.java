package me.contaria.seedqueue.mixin.included.worldpreview.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import me.contaria.seedqueue.worldpreview.WorldPreview;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.7.10 addition: the game mode packet queued for every preview posts "Your game mode has been updated"
 * to the chat, which is shared by all previews and the game, so it would fill up the chat on the Wall.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {

    @WrapWithCondition(
            method = "onGameStateChange",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/player/PlayerEntity;addMessage(Lnet/minecraft/text/Text;)V"
            )
    )
    private boolean doNotSendGameStateMessagesOnPreview(PlayerEntity player, Text message) {
        return !WorldPreview.renderingPreview;
    }
}
