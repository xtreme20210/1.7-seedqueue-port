package me.contaria.seedqueue.mixin.server.synchronization.biome.top_base_block;

import me.contaria.seedqueue.interfaces.SQBiome;
import net.minecraft.block.Block;
import net.minecraft.world.biome.ShatteredSavannaBiome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ShatteredSavannaBiome.class)
public abstract class SavannaBiomeShatteredSavannaBiomeMixin extends BiomeMixin {
    @Unique
    private final ThreadLocal<Block> threadedTopBlock = ThreadLocal.withInitial(() -> this.field_7204);
    @Unique
    private final ThreadLocal<Integer> threadedTopMeta = ThreadLocal.withInitial(() -> this.field_7205);
    @Unique
    private final ThreadLocal<Block> threadedBaseBlock = ThreadLocal.withInitial(() -> this.field_7206);

    // adding this constructor fixes a weird mixin bug
    // with merging the field initializers
    public SavannaBiomeShatteredSavannaBiomeMixin() {
    }

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/ShatteredSavannaBiome;field_7204:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 3
    )
    private void setThreadedTopBlock(ShatteredSavannaBiome biome, Block topBlock) {
        ((SQBiome) biome).seedQueue$setTopBlock(topBlock);
    }

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/ShatteredSavannaBiome;field_7205:I",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 2
    )
    private void setThreadedTopMeta(ShatteredSavannaBiome biome, int topMeta) {
        ((SQBiome) biome).seedQueue$setTopMeta(topMeta);
    }

    @Redirect(
            method = "method_6420",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/ShatteredSavannaBiome;field_7206:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.PUTFIELD
            ),
            require = 2
    )
    private void setThreadedBaseBlock(ShatteredSavannaBiome biome, Block baseBlock) {
        ((SQBiome) biome).seedQueue$setBaseBlock(baseBlock);
    }

    @Override
    public Block seedQueue$getTopBlock() {
        return this.threadedTopBlock.get();
    }

    @Override
    public void seedQueue$setTopBlock(Block block) {
        this.threadedTopBlock.set(block);
    }

    @Override
    public int seedQueue$getTopMeta() {
        return this.threadedTopMeta.get();
    }

    @Override
    public void seedQueue$setTopMeta(int meta) {
        this.threadedTopMeta.set(meta);
    }

    @Override
    public Block seedQueue$getBaseBlock() {
        return this.threadedBaseBlock.get();
    }

    @Override
    public void seedQueue$setBaseBlock(Block block) {
        this.threadedBaseBlock.set(block);
    }
}
