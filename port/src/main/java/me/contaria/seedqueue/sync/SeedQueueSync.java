package me.contaria.seedqueue.sync;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared state that replaces vanilla 1.7.10 statics and block/biome scratch fields that are not safe
 * when several integrated servers generate or tick at the same time.
 * <p>
 * Vanilla 1.7.10 only ever ran one server thread (plus the client thread), so a lot of world generation code keeps
 * scratch state in static fields or in fields of singleton objects (blocks, biomes, biome decorators).
 * With SeedQueue several server threads run concurrently, so this state is either made thread-local here
 * or guarded by a lock.
 */
public final class SeedQueueSync {
    /**
     * Guards biome decoration. {@code BiomeDecorator} is a per-biome singleton that throws
     * "Already decorating!!" when used concurrently, and decoration also uses shared feature instances
     * (per-biome tree features, the static {@code Biome.DOUBLE_PLANT_FEATURE}, static forest tree features).
     */
    public static final Object DECORATION_LOCK = new Object();

    /**
     * Guards stronghold layout and generation, which use static state in {@code StrongholdPieces}.
     */
    public static final Object STRONGHOLD_LOCK = new Object();

    /**
     * Replaces the static {@code FallingBlock.instantFall} flag that chunk generators toggle during population.
     */
    public static final ThreadLocal<Boolean> INSTANT_FALL = ThreadLocal.withInitial(() -> false);

    /**
     * Replaces the non-atomic static id counter of {@code ScheduledTick}.
     */
    public static final AtomicLong SCHEDULED_TICK_ID = new AtomicLong();

    /**
     * Replaces the scratch fields of the {@code FlowingFluidBlock} singletons.
     */
    public static final ThreadLocal<FluidScratch> FLUID_SCRATCH = ThreadLocal.withInitial(FluidScratch::new);

    private SeedQueueSync() {
    }

    public static final class FluidScratch {
        public final boolean[] optimalFlowDirections = new boolean[4];
        public final int[] flowCost = new int[4];
        public int neighborSourceBlocks;
    }
}
