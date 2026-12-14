package me.contaria.seedqueue.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ServerChunkProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkProvider.class)
public abstract class ServerChunkProviderMixin {

    @Shadow
    private ServerWorld world;

    /**
     * Before generating a chunk, vanilla tries to load it from disk, which opens (and creates) region files.
     * Queued worlds have never saved a chunk, so this is skipped.
     * <p>
     * This also keeps queued worlds away from the global region file cache: the client closes every region file
     * ({@code RegionIo.clearRegionFormats}) whenever it leaves a world.
     */
    @WrapOperation(
            method = "getOrGenerateChunk",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/chunk/ServerChunkProvider;loadChunk(II)Lnet/minecraft/world/chunk/Chunk;"
            )
    )
    private Chunk skipLoadingChunkInQueue(ServerChunkProvider provider, int x, int z, Operation<Chunk> original) {
        // the world's server field is still null while the World constructor finds the spawn point,
        // so fall back to the server of the current thread (see MinecraftServerMixin#getServerForCurrentThread)
        MinecraftServer server = this.world.getServer();
        if (server == null) {
            server = MinecraftServer.getServer();
        }
        if (server != null && ((SQMinecraftServer) server).seedQueue$inQueue()) {
            return null;
        }
        return original.call(provider, x, z);
    }
}
