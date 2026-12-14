package me.contaria.seedqueue.mixin.server.sync;

import me.contaria.seedqueue.interfaces.SQBiome;
import net.minecraft.block.Block;
import net.minecraft.world.biome.Biome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Biomes are global singletons, but some surface builders work by temporarily changing the biome's surface blocks
 * ({@code field_7204} top block, {@code field_7205} top block meta, {@code field_7206} filler block) and then running
 * the shared surface builder ({@code method_6426}): Extreme Hills (stone/gravel tops), Shattered Savanna
 * (stone/coarse dirt) and Taiga (podzol/coarse dirt in mega taigas). Cave and ravine carving also read the top block
 * when they open up the surface.
 * <p>
 * With several worlds generating at once, these threads overwrite each other's surface blocks, producing for example
 * grass instead of stone in Extreme Hills (found by {@code SeedQueueDeterminismTest}). Every thread gets its own copy of
 * the surface blocks instead, starting from the values set in the biome's constructor. Since each world generates on its
 * own server thread, every world sees exactly what it would see generating alone.
 */
@Mixin(Biome.class)
public abstract class BiomeMixin implements SQBiome {

    @Shadow
    public Block field_7204;

    @Shadow
    public int field_7205;

    @Shadow
    public Block field_7206;

    @Unique
    private final ThreadLocal<SurfaceBlocks> seedQueue$surfaceBlocks = ThreadLocal.withInitial(() -> new SurfaceBlocks(this.field_7204, this.field_7205, this.field_7206));

    /**
     * Debug only: {@code -Dseedqueue.debug.sharedSurfaceBlocks=true} restores vanilla's shared surface blocks.
     * Used as a known race to check that {@code SeedQueueDeterminismTest} detects it.
     */
    @Unique
    private static final boolean SHARED = Boolean.getBoolean("seedqueue.debug.sharedSurfaceBlocks");

    @Override
    public Block seedQueue$getTopBlock() {
        return SHARED ? this.field_7204 : this.seedQueue$surfaceBlocks.get().topBlock;
    }

    @Override
    public int seedQueue$getTopMeta() {
        return SHARED ? this.field_7205 : this.seedQueue$surfaceBlocks.get().topMeta;
    }

    @Override
    public Block seedQueue$getBaseBlock() {
        return SHARED ? this.field_7206 : this.seedQueue$surfaceBlocks.get().baseBlock;
    }

    @Override
    public void seedQueue$setTopBlock(Block block) {
        if (SHARED) {
            this.field_7204 = block;
            return;
        }
        this.seedQueue$surfaceBlocks.get().topBlock = block;
    }

    @Override
    public void seedQueue$setTopMeta(int meta) {
        if (SHARED) {
            this.field_7205 = meta;
            return;
        }
        this.seedQueue$surfaceBlocks.get().topMeta = meta;
    }

    @Override
    public void seedQueue$setBaseBlock(Block block) {
        if (SHARED) {
            this.field_7206 = block;
            return;
        }
        this.seedQueue$surfaceBlocks.get().baseBlock = block;
    }

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7204:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.GETFIELD
            ),
            require = 2
    )
    private Block getThreadTopBlock(Biome biome) {
        return ((SQBiome) biome).seedQueue$getTopBlock();
    }

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7205:I",
                    opcode = Opcodes.GETFIELD
            ),
            require = 2
    )
    private int getThreadTopMeta(Biome biome) {
        return ((SQBiome) biome).seedQueue$getTopMeta();
    }

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7206:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.GETFIELD
            ),
            require = 2
    )
    private Block getThreadBaseBlock(Biome biome) {
        return ((SQBiome) biome).seedQueue$getBaseBlock();
    }

    @Unique
    private static final class SurfaceBlocks {
        private Block topBlock;
        private int topMeta;
        private Block baseBlock;

        private SurfaceBlocks(Block topBlock, int topMeta, Block baseBlock) {
            this.topBlock = topBlock;
            this.topMeta = topMeta;
            this.baseBlock = baseBlock;
        }
    }
}
