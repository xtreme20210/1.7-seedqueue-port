package me.contaria.seedqueue.mixin.server.synchronization;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.contaria.seedqueue.interfaces.SQFileIoThread;
import me.contaria.seedqueue.mixin.accessor.ThreadedAnvilChunkStorageAccessor;
import net.minecraft.util.FileIoCallback;
import net.minecraft.util.FileIoThread;
import net.minecraft.world.chunk.ThreadedAnvilChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.10 only (1.8.9 SeedQueue leaves stopping worlds to FastReset).
 * <p>
 * {@link FileIoThread} is one global queue of chunk storages for every world. When a world stops,
 * {@code AnvilWorldSaveHandler#clear} calls {@code waitUntilComplete}, which waits until the IO thread has finished
 * <b>every</b> storage it was ever given ({@code callbackCount == callbacksCompleted}). With SeedQueue other worlds
 * keep saving while one stops, so that moment may never come, and {@code callbackCount++} is not atomic, so two worlds
 * registering at once can lose an increment and make the counts unequal forever. Either way every stopping world
 * hung in {@code ServerWorld#close} with all of its memory (found by {@code SeedQueueSoakTest}: a stuck server per
 * played world until the game ran out of memory).
 * <p>
 * The stopping world now only waits for its own storages, see {@code AnvilWorldSaveHandlerMixin}. It also writes its
 * remaining chunks itself instead of only waiting: writing one world takes about 2 seconds on the one IO thread,
 * and with fast resets several worlds stop at once, so they queued up behind each other (the soak test reset faster
 * than the IO thread could write and ran out of memory). A storage hands out each chunk only once (under its own
 * lock) and region file writes are synchronized, so the IO thread and the stopping thread can share the work.
 */
@Mixin(FileIoThread.class)
public abstract class FileIoThreadMixin implements SQFileIoThread {
    @Shadow
    private List<?> callbacks;
    @Shadow
    private volatile boolean waiting;

    @Unique
    private int waiters;

    @WrapMethod(
            method = "registerCallback"
    )
    private void synchronizeRegisterCallback(FileIoCallback callback, Operation<Void> original) {
        synchronized (this) {
            original.call(callback);
        }
    }

    @Override
    public void seedQueue$waitUntilComplete(File worldDir) throws InterruptedException {
        this.seedQueue$startWaiting();
        try {
            Path worldPath = worldDir.getAbsoluteFile().toPath().normalize();
            List<FileIoCallback> storages;
            while (!(storages = this.getStoragesIn(worldPath)).isEmpty()) {
                for (FileIoCallback storage : storages) {
                    // saveNextChunk returns false once nothing is left to write
                    while (storage.saveNextChunk()) {
                        Thread.yield();
                    }
                }
                // the IO thread removes the storages once it sees they are empty
                Thread.sleep(10L);
            }
        } finally {
            this.seedQueue$stopWaiting();
        }
    }

    @Override
    public synchronized void seedQueue$startWaiting() {
        this.waiters++;
        // makes the IO thread write without pausing between chunks, like vanilla's waitUntilComplete
        this.waiting = true;
    }

    @Override
    public synchronized void seedQueue$stopWaiting() {
        if (--this.waiters == 0) {
            this.waiting = false;
        }
    }

    /**
     * A storage stays in {@link #callbacks} until it has no chunks left to write; the IO thread removes it after it
     * finds it empty.
     */
    @Unique
    private List<FileIoCallback> getStoragesIn(Path worldPath) {
        List<FileIoCallback> storages = new ArrayList<>();
        synchronized (this.callbacks) {
            for (Object callback : this.callbacks) {
                if (callback instanceof ThreadedAnvilChunkStorage) {
                    File location = ((ThreadedAnvilChunkStorageAccessor) callback).seedQueue$getSaveLocation();
                    if (location.getAbsoluteFile().toPath().normalize().startsWith(worldPath)) {
                        storages.add((FileIoCallback) callback);
                    }
                }
            }
        }
        return storages;
    }
}
