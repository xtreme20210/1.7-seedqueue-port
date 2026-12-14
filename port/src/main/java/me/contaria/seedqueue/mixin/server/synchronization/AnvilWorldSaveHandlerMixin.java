package me.contaria.seedqueue.mixin.server.synchronization;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.interfaces.SQFileIoThread;
import me.contaria.seedqueue.mixin.accessor.RegionIoAccessor;
import net.minecraft.util.FileIoThread;
import net.minecraft.world.AnvilWorldSaveHandler;
import net.minecraft.world.WorldSaveHandler;
import net.minecraft.world.chunk.RegionFileFormat;
import net.minecraft.world.chunk.RegionIo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.File;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;

/**
 * 1.7.10 only (1.8.9 SeedQueue leaves stopping worlds to FastReset).
 * <p>
 * When a world stops, {@code ServerWorld#close} calls {@link AnvilWorldSaveHandler#clear}, which waits for the global
 * {@link FileIoThread} to finish the chunks of every world, then closes the region files of every world.
 * With SeedQueue other worlds are still running: the wait can last forever (see {@link FileIoThreadMixin}), and
 * closing their region files makes their next chunk write fail ("Stream Closed").
 * Both now only apply to the world that is stopping.
 */
@Mixin(AnvilWorldSaveHandler.class)
public abstract class AnvilWorldSaveHandlerMixin {

    @WrapOperation(
            method = "clear",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/FileIoThread;waitUntilComplete()V"
            )
    )
    private void waitForThisWorldOnly(FileIoThread thread, Operation<Void> original) {
        long start = System.nanoTime();
        try {
            ((SQFileIoThread) thread).seedQueue$waitUntilComplete(this.seedQueue$getWorldDir());
            if (me.contaria.seedqueue.debug.SeedQueueAutoTest.ENABLED) {
                me.contaria.seedqueue.SeedQueue.LOGGER.info("SeedQueue-Debug | {} waited {}ms for its chunks to be written", this.seedQueue$getWorldDir().getName(), (System.nanoTime() - start) / 1000000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @WrapOperation(
            method = "clear",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/chunk/RegionIo;clearRegionFormats()V"
            )
    )
    private void closeThisWorldsRegionFilesOnly(Operation<Void> original) {
        Path worldPath = this.seedQueue$getWorldDir().getAbsoluteFile().toPath().normalize();
        // RegionIo's methods are static synchronized
        synchronized (RegionIo.class) {
            Iterator<? extends Map.Entry<?, ?>> iterator = RegionIoAccessor.seedQueue$getFormats().entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<?, ?> entry = iterator.next();
                if (!((File) entry.getKey()).getAbsoluteFile().toPath().normalize().startsWith(worldPath)) {
                    continue;
                }
                try {
                    if (entry.getValue() != null) {
                        ((RegionFileFormat) entry.getValue()).close();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                iterator.remove();
            }
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private File seedQueue$getWorldDir() {
        return ((WorldSaveHandler) (Object) this).getWorldFolder();
    }
}
