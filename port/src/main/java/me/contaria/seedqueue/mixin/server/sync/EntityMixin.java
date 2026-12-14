package me.contaria.seedqueue.mixin.server.sync;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Entity ids come from a non-atomic static counter shared by every server and the client
 * (particles are entities in 1.7.10). Concurrent servers could hand out duplicate ids.
 * Like SeedQueue's 1.16 EntityMixin, ids are counted per server instead, starting from the global counter
 * so they still look like vanilla ids.
 */
@Mixin(value = Entity.class, priority = 500)
public abstract class EntityMixin {

    @WrapOperation(
            method = "<init>",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/entity/Entity;entityId:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void incrementEntityIdPerServer(Entity entity, int id, Operation<Void> original, @Local(argsOnly = true) World world) {
        MinecraftServer server = null;
        if (world instanceof ServerWorld) {
            server = ((ServerWorld) world).getServer();
        } else if (world != null && world.isClient) {
            // for entities created clientside, use the entity id counter of the currently active server
            // this preserves the behaviour of clientside entities affecting the serverside id counter
            server = MinecraftClient.getInstance().getServer();
        }
        if (server != null) {
            id = ((SQMinecraftServer) server).seedQueue$incrementAndGetEntityID();
        }
        original.call(entity, id);
    }
}
