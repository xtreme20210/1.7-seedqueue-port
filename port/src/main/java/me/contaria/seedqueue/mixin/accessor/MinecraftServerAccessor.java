package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {
    @Accessor("instance")
    static void seedQueue$setInstance(MinecraftServer server) {
        throw new UnsupportedOperationException();
    }
}
