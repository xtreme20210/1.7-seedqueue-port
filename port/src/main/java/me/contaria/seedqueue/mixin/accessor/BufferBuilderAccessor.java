package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.client.render.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 1.7.10's BufferBuilder is a chunk section renderer (MCP: WorldRenderer).
 */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccessor {
    @Accessor("building")
    boolean seedQueue$isBuilt();
}
