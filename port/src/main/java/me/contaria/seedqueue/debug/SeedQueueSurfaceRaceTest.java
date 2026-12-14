package me.contaria.seedqueue.debug;

import me.contaria.seedqueue.SeedQueue;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.ExtremeHillsBiome;
import net.minecraft.world.biome.ShatteredSavannaBiome;
import net.minecraft.world.biome.TaigaBiome;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.*;

/**
 * Development-only stress test for the biome surface block race, enabled with {@code -Dseedqueue.autotest.mode=surface}.
 * <p>
 * The determinism test only hits this race when two worlds happen to build the surface of the same kind of biome at the
 * same moment, which is rare. This calls the surface builders that change their biome's surface blocks
 * (Extreme Hills, Shattered Savanna, Taiga, every variant) directly, on synthetic chunks: first on one thread as the
 * reference, then on many threads at once, and compares every chunk.
 * <p>
 * {@code -Dseedqueue.debug.sharedSurfaceBlocks=true} restores vanilla's shared surface blocks, which must fail.
 */
public final class SeedQueueSurfaceRaceTest {
    public static final boolean ENABLED = SeedQueueAutoTest.ENABLED && "surface".equals(System.getProperty("seedqueue.autotest.mode"));
    private static final int TASKS = Integer.getInteger("seedqueue.autotest.surfaceTasks", 3000);
    private static final int THREADS = Integer.getInteger("seedqueue.autotest.surfaceThreads", 8);
    private static final int ROUNDS = 3;

    private static boolean done;

    private SeedQueueSurfaceRaceTest() {
    }

    public static boolean isDone() {
        return done;
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (done || !(client.currentScreen instanceof TitleScreen)) {
            return;
        }
        done = true;
        boolean passed;
        try {
            passed = run();
        } catch (Exception e) {
            SeedQueue.LOGGER.error("SeedQueue-SurfaceTest | FAIL: test crashed", e);
            passed = false;
        }
        log(passed ? "PASSED" : "FAILED");
        client.scheduleStop();
    }

    private static boolean run() throws Exception {
        List<Biome> biomes = new ArrayList<>();
        for (Biome biome : Biome.getBiomes()) {
            if (biome instanceof ExtremeHillsBiome || biome instanceof ShatteredSavannaBiome || biome instanceof TaigaBiome) {
                biomes.add(biome);
            }
        }
        log("Biomes: " + biomes.size() + ", tasks: " + TASKS + " chunks, threads: " + THREADS + ", shared surface blocks (negative control): " + Boolean.getBoolean("seedqueue.debug.sharedSurfaceBlocks"));

        long start = System.currentTimeMillis();
        long[] expected = new long[TASKS];
        for (int task = 0; task < TASKS; task++) {
            expected[task] = buildChunk(biomes, task);
        }
        log("Single-threaded reference done in " + (System.currentTimeMillis() - start) + "ms.");

        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        boolean passed = true;
        try {
            for (int round = 1; round <= ROUNDS; round++) {
                long[] actual = new long[TASKS];
                CountDownLatch startLatch = new CountDownLatch(1);
                List<Future<?>> futures = new ArrayList<>();
                for (int thread = 0; thread < THREADS; thread++) {
                    int offset = thread;
                    futures.add(executor.submit(() -> {
                        startLatch.await();
                        // each thread builds an interleaved share of the chunks, so threads build different biomes at the same time
                        for (int task = offset; task < TASKS; task += THREADS) {
                            actual[task] = buildChunk(biomes, task);
                        }
                        return null;
                    }));
                }
                start = System.currentTimeMillis();
                startLatch.countDown();
                for (Future<?> future : futures) {
                    future.get();
                }
                int differing = 0;
                for (int task = 0; task < TASKS; task++) {
                    if (actual[task] != expected[task]) {
                        differing++;
                    }
                }
                log("Round " + round + ": " + differing + "/" + TASKS + " chunks differ from the reference (" + (System.currentTimeMillis() - start) + "ms).");
                if (differing != 0) {
                    passed = false;
                }
            }
        } finally {
            executor.shutdownNow();
        }
        return passed;
    }

    /**
     * Builds the surface of one synthetic chunk and returns a hash of its blocks and metadata.
     */
    private static long buildChunk(List<Biome> biomes, int task) {
        Biome biome = biomes.get(task % biomes.size());
        Random random = new Random(task);
        Block[] blocks = new Block[16 * 16 * 256];
        byte[] metas = new byte[blocks.length];
        int height = 60 + task % 40;
        for (int column = 0; column < 256; column++) {
            for (int y = 0; y < 256; y++) {
                blocks[column * 256 + y] = y < height ? Blocks.STONE : (y < 63 ? Blocks.WATER : Blocks.AIR);
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                // the noise value decides between the surface variants (grass, dirt, coarse dirt, podzol, stone, gravel)
                double noise = ((x * 31 + z * 17 + task * 7) % 700) / 100.0 - 3.5;
                biome.method_6420(null, random, blocks, metas, task * 16 + x, z, noise);
            }
        }
        long hash = 1125899906842597L;
        for (int i = 0; i < blocks.length; i++) {
            hash = 31 * hash + Block.getIdByBlock(blocks[i]);
            hash = 31 * hash + metas[i];
        }
        return hash;
    }

    private static void log(String message) {
        SeedQueue.LOGGER.info("SeedQueue-SurfaceTest | {}", message);
    }

}
