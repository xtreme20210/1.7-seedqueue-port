package me.contaria.seedqueue.mixin.server.synchronization.biome.top_base_block;

import me.contaria.seedqueue.interfaces.SQBiome;
import net.minecraft.block.Block;
import net.minecraft.world.biome.Biome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1.7.10: field_7204 is the top block, field_7205 its meta and field_7206 the base block, method_6426 is the shared
 * surface builder (1.8.9: method_8590).
 */
@Mixin(Biome.class)
public abstract class BiomeMixin implements SQBiome {
    @Shadow
    public Block field_7204;
    @Shadow
    public int field_7205;
    @Shadow
    public Block field_7206;

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7204:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private Block getThreadedTopBlock(Biome biome) {
        return this.seedQueue$getTopBlock();
    }

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7205:I",
                    opcode = Opcodes.GETFIELD
            )
    )
    private int getThreadedTopMeta(Biome biome) {
        return this.seedQueue$getTopMeta();
    }

    @Redirect(
            method = "method_6426",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/biome/Biome;field_7206:Lnet/minecraft/block/Block;",
                    opcode = Opcodes.GETFIELD
            )
    )
    private Block getThreadedBaseBlock(Biome biome) {
        return this.seedQueue$getBaseBlock();
    }

    @Override
    public Block seedQueue$getTopBlock() {
        return this.field_7204;
    }

    @Override
    public void seedQueue$setTopBlock(Block block) {
        throw new RuntimeException("Tried to set un-synchronized Biome#topBlock!");
    }

    @Override
    public int seedQueue$getTopMeta() {
        return this.field_7205;
    }

    @Override
    public void seedQueue$setTopMeta(int meta) {
        throw new RuntimeException("Tried to set un-synchronized Biome#topBlock meta!");
    }

    @Override
    public Block seedQueue$getBaseBlock() {
        return this.field_7206;
    }

    @Override
    public void seedQueue$setBaseBlock(Block block) {
        throw new RuntimeException("Tried to set un-synchronized Biome#baseBlock!");
    }
}
