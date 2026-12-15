package me.contaria.seedqueue.mixin.server.synchronization.biome.decorator;

import me.contaria.seedqueue.interfaces.SQBiomeDecorator;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeDecorator;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Random;

/**
 * 1.7.10: decorate is method_3848, the chunk position is stored as two ints (field_4689, field_4690) instead of
 * startPos, and there are no customized world properties. 1.7.10's ore features are fixed and immutable, so they
 * don't have to be recreated like in 1.8.9 SeedQueue.
 * <p>
 * 1.7.10 addition: plains set flowersPerChunk and grassPerChunk per chunk, see PlainsBiomeMixin.
 */
@Mixin(BiomeDecorator.class)
public abstract class BiomeDecoratorMixin implements SQBiomeDecorator {
    @Shadow
    protected int flowersPerChunk;
    @Shadow
    protected int grassPerChunk;

    @Unique
    protected final ThreadLocal<World> threadedWorld = new ThreadLocal<>();
    @Unique
    protected final ThreadLocal<Random> threadedRandom = new ThreadLocal<>();
    @Unique
    protected final ThreadLocal<Integer> threadedChunkX = new ThreadLocal<>();
    @Unique
    protected final ThreadLocal<Integer> threadedChunkZ = new ThreadLocal<>();
    @Unique
    private final ThreadLocal<Integer> threadedFlowersPerChunk = new ThreadLocal<>();
    @Unique
    private final ThreadLocal<Integer> threadedGrassPerChunk = new ThreadLocal<>();

    @Redirect(
            method = "method_3848",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;world:Lnet/minecraft/world/World;",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedWorld(BiomeDecorator decorator, World world) {
        this.threadedWorld.set(world);
    }

    @Redirect(
            method = "method_3848",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;random:Ljava/util/Random;",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedRandom(BiomeDecorator decorator, Random random) {
        this.threadedRandom.set(random);
    }

    @Redirect(
            method = "method_3848",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;field_4689:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedChunkX(BiomeDecorator decorator, int chunkX) {
        this.threadedChunkX.set(chunkX);
    }

    @Redirect(
            method = "method_3848",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;field_4690:I",
                    opcode = Opcodes.PUTFIELD
            )
    )
    private void setThreadedChunkZ(BiomeDecorator decorator, int chunkZ) {
        this.threadedChunkZ.set(chunkZ);
    }

    @Inject(
            method = "method_3848",
            at = @At("TAIL")
    )
    private void removeThreadLocals(CallbackInfo ci) {
        this.threadedWorld.remove();
        this.threadedRandom.remove();
        this.threadedChunkX.remove();
        this.threadedChunkZ.remove();
        this.threadedFlowersPerChunk.remove();
        this.threadedGrassPerChunk.remove();
    }

    @Override
    public void seedQueue$setThreadedFlowersPerChunk(int flowersPerChunk) {
        this.threadedFlowersPerChunk.set(flowersPerChunk);
    }

    @Override
    public void seedQueue$setThreadedGrassPerChunk(int grassPerChunk) {
        this.threadedGrassPerChunk.set(grassPerChunk);
    }

    @Redirect(
            method = "generate",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;flowersPerChunk:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedFlowersPerChunk(BiomeDecorator decorator) {
        Integer flowersPerChunk = this.threadedFlowersPerChunk.get();
        return flowersPerChunk != null ? flowersPerChunk : this.flowersPerChunk;
    }

    @Redirect(
            method = "generate",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;grassPerChunk:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedGrassPerChunk(BiomeDecorator decorator) {
        Integer grassPerChunk = this.threadedGrassPerChunk.get();
        return grassPerChunk != null ? grassPerChunk : this.grassPerChunk;
    }

    @Redirect(
            method = {
                    "method_3848",
                    "generate",
                    "generateOre",
                    "method_3850",
                    "generateOres"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;world:Lnet/minecraft/world/World;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private World getThreadedWorld(BiomeDecorator decorator) {
        return this.threadedWorld.get();
    }

    @Redirect(
            method = {
                    "generate",
                    "generateOre",
                    "method_3850",
                    "generateOres"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;random:Ljava/util/Random;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private Random getThreadedRandom(BiomeDecorator decorator) {
        return this.threadedRandom.get();
    }

    @Redirect(
            method = {
                    "generate",
                    "generateOre",
                    "method_3850",
                    "generateOres"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;field_4689:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedChunkX(BiomeDecorator decorator) {
        return this.threadedChunkX.get();
    }

    @Redirect(
            method = {
                    "generate",
                    "generateOre",
                    "method_3850",
                    "generateOres"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/BiomeDecorator;field_4690:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedChunkZ(BiomeDecorator decorator) {
        return this.threadedChunkZ.get();
    }
}
