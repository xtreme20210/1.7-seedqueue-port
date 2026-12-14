package me.contaria.seedqueue.mixin.server.synchronization.get_server;

import net.minecraft.client.MinecraftClient;
import net.minecraft.server.MinecraftServer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {

    @Unique
    private static final ThreadLocal<MinecraftServer> threadedInstance = new ThreadLocal<>();

    @Inject(
            method = "run",
            at = @At("HEAD")
    )
    private void setThreadLocalInstance(CallbackInfo ci) {
        threadedInstance.set((MinecraftServer) (Object) this);
    }

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/server/MinecraftServer;instance:Lnet/minecraft/server/MinecraftServer;",
                    opcode = Opcodes.PUTSTATIC
            )
    )
    private void noStaticServerInstance(MinecraftServer server) {
    }

    /**
     * @author contaria
     * @reason Since SeedQueue can load multiple servers at the same time, a static instance doesn't work
     * <p>
     * 1.7.10: other threads fall back to the client's server instead of throwing like 1.8.9 SeedQueue.
     * In 1.7.10 some packets are handled directly on Netty threads (1.8 moved all packet handling to the main threads),
     * and those belong to the played server.
     */
    @Overwrite
    public static MinecraftServer getServer() {
        MinecraftServer server = threadedInstance.get();
        if (server != null) {
            return server;
        }
        return MinecraftClient.getInstance().getServer();
    }
}
