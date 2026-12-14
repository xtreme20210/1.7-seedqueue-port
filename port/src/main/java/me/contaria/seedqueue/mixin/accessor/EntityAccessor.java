package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityAccessor {
    @Accessor("entityCount")
    static int seedQueue$getEntityCount() {
        throw new UnsupportedOperationException();
    }
}
