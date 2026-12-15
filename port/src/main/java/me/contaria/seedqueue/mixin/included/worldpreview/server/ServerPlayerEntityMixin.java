package me.contaria.seedqueue.mixin.included.worldpreview.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import me.contaria.seedqueue.worldpreview.WPFakeServerPlayerEntity;
import me.contaria.seedqueue.worldpreview.interfaces.WPMinecraftServer;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.ServerStatHandler;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityMixin {

    /**
     * 1.8.9 modifies the BlockPos passed to ServerWorld#getTopPosition.
     * 1.7.10 keeps the x and z coordinates in locals and passes them to ServerWorld#method_3708 (getTopY),
     * so the locals are replaced before that call.
     */
    @WrapOperation(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/world/ServerWorld;method_3708(II)I"
            )
    )
    private int setPreviewSpawnPos(ServerWorld world, int x, int z, Operation<Integer> original, @Local(argsOnly = true) MinecraftServer minecraftServer, @Local(ordinal = 0) LocalIntRef xRef, @Local(ordinal = 1) LocalIntRef zRef) {
        WPMinecraftServer server = (WPMinecraftServer) minecraftServer;
        BlockPos spawnPos = server.worldpreview$getPreviewSpawnPos();
        if (spawnPos != null) {
            if (!this.isWorldPreviewFakePlayer()) {
                server.worldpreview$clearPreviewSpawnPos();
            }
            xRef.set(x = spawnPos.x);
            zRef.set(z = spawnPos.z);
        }
        return original.call(world, x, z);
    }

    @WrapOperation(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/PlayerManager;createStatHandler(Lnet/minecraft/entity/player/PlayerEntity;)Lnet/minecraft/stat/ServerStatHandler;"
            )
    )
    private ServerStatHandler doNotCreateStatHandler(PlayerManager playerManager, PlayerEntity player, Operation<ServerStatHandler> original) {
        if (this.isWorldPreviewFakePlayer()) {
            return null;
        }
        return original.call(playerManager, player);
    }

    @Unique
    private boolean isWorldPreviewFakePlayer() {
        return (Object) this instanceof WPFakeServerPlayerEntity;
    }
}
