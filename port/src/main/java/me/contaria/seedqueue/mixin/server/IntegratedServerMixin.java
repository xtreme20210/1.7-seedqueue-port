package me.contaria.seedqueue.mixin.server;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * {@code IntegratedServer#setupWorld()} is the integrated server's tick.
 */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {

    /**
     * The integrated server pauses (and runs "Saving and pausing game...", writing every chunk) when the client is paused.
     * Queued servers must not follow the client's pause state.
     */
    @ModifyExpressionValue(
            method = "setupWorld()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;getNetworkHandler()Lnet/minecraft/client/network/ClientPlayNetworkHandler;"
            )
    )
    private ClientPlayNetworkHandler doNotPauseBackgroundWorlds(ClientPlayNetworkHandler networkHandler) {
        if (((SQMinecraftServer) this).seedQueue$inQueue()) {
            return null;
        }
        return networkHandler;
    }

    /**
     * The integrated server copies the client's render distance every tick. Queued servers keep their own.
     */
    @ModifyExpressionValue(
            method = "setupWorld()V",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/option/GameOptions;viewDistance:I"
            )
    )
    private int doNotChangeViewDistanceInQueue(int viewDistance) {
        if (((SQMinecraftServer) this).seedQueue$inQueue()) {
            return ((IntegratedServer) (Object) this).getPlayerManager().getViewDistance();
        }
        return viewDistance;
    }
}
