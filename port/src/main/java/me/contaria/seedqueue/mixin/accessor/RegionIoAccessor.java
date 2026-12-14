package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.world.chunk.RegionIo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(RegionIo.class)
public interface RegionIoAccessor {
    @Accessor("FORMATS")
    static Map<?, ?> seedQueue$getFormats() {
        throw new UnsupportedOperationException();
    }
}
