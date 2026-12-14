package me.contaria.seedqueue.mixin.server.sync;

import net.minecraft.util.collection.IntArrayCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link IntArrayCache} ("IntCache") is fully static. Its methods are synchronized, but {@link IntArrayCache#clear}
 * returns every array handed out since the last clear to the pool, including arrays that another thread is still using
 * for its biome layers. Concurrent world generation would then share int arrays across threads and corrupt biomes.
 * <p>
 * Every thread gets its own cache instead. The logic is unchanged from vanilla.
 */
@Mixin(IntArrayCache.class)
public abstract class IntArrayCacheMixin {

    @Unique
    private static final ThreadLocal<Cache> seedQueue$CACHE = ThreadLocal.withInitial(Cache::new);

    /**
     * Debug only: {@code -Dseedqueue.debug.sharedIntCache=true} restores vanilla's single shared cache.
     * Used as a known race to check that {@code SeedQueueDeterminismTest} detects races.
     */
    @Unique
    private static final Cache seedQueue$SHARED_CACHE = Boolean.getBoolean("seedqueue.debug.sharedIntCache") ? new Cache() : null;

    /**
     * @author contaria
     * @reason Make the cache thread-local.
     */
    @Overwrite
    public static int[] get(int index) {
        if (seedQueue$SHARED_CACHE != null) {
            synchronized (seedQueue$SHARED_CACHE) {
                return seedQueue$SHARED_CACHE.get(index);
            }
        }
        return seedQueue$CACHE.get().get(index);
    }

    /**
     * @author contaria
     * @reason Make the cache thread-local.
     */
    @Overwrite
    public static void clear() {
        if (seedQueue$SHARED_CACHE != null) {
            synchronized (seedQueue$SHARED_CACHE) {
                seedQueue$SHARED_CACHE.clear();
            }
            return;
        }
        seedQueue$CACHE.get().clear();
    }

    /**
     * @author contaria
     * @reason Make the cache thread-local.
     */
    @Overwrite
    public static String asString() {
        if (seedQueue$SHARED_CACHE != null) {
            synchronized (seedQueue$SHARED_CACHE) {
                return seedQueue$SHARED_CACHE.asString();
            }
        }
        return seedQueue$CACHE.get().asString();
    }

    @Unique
    private static final class Cache {
        private int size = 256;
        private final List<int[]> tcache = new ArrayList<>();
        private final List<int[]> tallocated = new ArrayList<>();
        private final List<int[]> cache = new ArrayList<>();
        private final List<int[]> allocated = new ArrayList<>();

        private int[] get(int index) {
            if (index <= 256) {
                if (this.tcache.isEmpty()) {
                    int[] array = new int[256];
                    this.tallocated.add(array);
                    return array;
                }
                int[] array = this.tcache.remove(this.tcache.size() - 1);
                this.tallocated.add(array);
                return array;
            }
            if (index > this.size) {
                this.size = index;
                this.cache.clear();
                this.allocated.clear();
                int[] array = new int[this.size];
                this.allocated.add(array);
                return array;
            }
            if (this.cache.isEmpty()) {
                int[] array = new int[this.size];
                this.allocated.add(array);
                return array;
            }
            int[] array = this.cache.remove(this.cache.size() - 1);
            this.allocated.add(array);
            return array;
        }

        private void clear() {
            if (!this.cache.isEmpty()) {
                this.cache.remove(this.cache.size() - 1);
            }
            if (!this.tcache.isEmpty()) {
                this.tcache.remove(this.tcache.size() - 1);
            }
            this.cache.addAll(this.allocated);
            this.tcache.addAll(this.tallocated);
            this.allocated.clear();
            this.tallocated.clear();
        }

        private String asString() {
            return "cache: " + this.cache.size() + ", tcache: " + this.tcache.size() + ", allocated: " + this.allocated.size() + ", tallocated: " + this.tallocated.size();
        }
    }
}
