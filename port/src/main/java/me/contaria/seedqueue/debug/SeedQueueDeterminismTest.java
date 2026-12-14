package me.contaria.seedqueue.debug;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.mixin.accessor.ServerChunkProviderAccessor;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.level.LevelInfo;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Development-only world generation determinism test, enabled with {@code -Dseedqueue.autotest.mode=determinism}.
 * <p>
 * Thread-safety bugs in world generation don't always crash, they can silently produce a different world for the same
 * seed. This generates a fixed set of seeds through SeedQueue several times: twice one world at a time (the baseline,
 * which also proves generation is deterministic at all), then several rounds with all worlds generating at once.
 * Every chunk loaded once the spawn area is generated is fingerprinted (blocks + metadata, biomes, entities,
 * block entities), and every round must match the baseline exactly.
 * <p>
 * {@code -Dseedqueue.debug.sharedIntCache=true} restores vanilla's shared IntCache as a known race,
 * to check that this test detects races at all.
 */
public final class SeedQueueDeterminismTest {
    public static final boolean ENABLED = SeedQueueAutoTest.ENABLED && "determinism".equals(System.getProperty("seedqueue.autotest.mode"));

    private static final long[] SEEDS = {1L, 2L, 404L, 8675309L, 1234567890L, -4172144997902289642L, 3257840388504953787L, 64L};
    private static final int SEED_COUNT = Math.min(SEEDS.length, Integer.getInteger("seedqueue.autotest.seeds", 6));
    /**
     * Rotates the order the seeds are queued in, to tell order effects from seed effects.
     */
    private static final int SEED_ORDER_OFFSET = Integer.getInteger("seedqueue.autotest.seedOrderOffset", 0);
    private static final int CONCURRENT_ROUNDS = Integer.getInteger("seedqueue.autotest.rounds", 2);
    private static final long PHASE_TIMEOUT_MS = 300_000;

    private static final String[] CATEGORIES = {"blocks", "biomes", "entities", "block entities"};

    /**
     * phase name -> seed -> chunk position -> fingerprint per category
     */
    private static final Map<String, Map<Long, Map<Long, long[]>>> RESULTS = new ConcurrentHashMap<>();
    private static final Queue<Long> PENDING_SEEDS = new ConcurrentLinkedQueue<>();
    private static final List<String> PHASES = new ArrayList<>();
    private static final Map<String, Integer> PHASE_CONCURRENCY = new HashMap<>();
    private static volatile String currentPhase;

    private static volatile boolean busy;
    private static volatile int busyTicks;
    private static volatile double busyStartX;
    private static volatile double busyStartZ;

    /**
     * Called at the start of every server tick. In the busy phases the played world's players are teleported
     * across new terrain, so the played world generates, populates and ticks new chunks while the queue generates.
     * Teleporting from the server is authoritative, client-side jumps would be rejected as "moved wrongly".
     */
    public static void onServerTick(MinecraftServer server) {
        if (!busy || server != MinecraftClient.getInstance().getServer() || ((me.contaria.seedqueue.interfaces.SQMinecraftServer) server).seedQueue$inQueue()) {
            return;
        }
        int ticks = busyTicks++;
        for (Object object : server.getPlayerManager().players) {
            ServerPlayerEntity player = (ServerPlayerEntity) object;
            if (player.networkHandler != null) {
                player.networkHandler.requestTeleport(busyStartX + ticks * 6.0, 120.0, busyStartZ, player.yaw, player.pitch);
            }
        }
    }

    private static State state = State.WAITING_FOR_TITLE;
    private static int phaseIndex;
    private static long stateStart;

    static {
        for (int i = 1; i <= 2; i++) {
            addPhase("solo-" + i, 1);
        }
        for (int i = 1; i <= CONCURRENT_ROUNDS; i++) {
            addPhase("concurrent-" + i, SEED_COUNT);
        }
        // the played world generates and ticks new terrain while the queue generates, like a player running around
        for (int i = 1; i <= CONCURRENT_ROUNDS; i++) {
            addPhase("busy-" + i, SEED_COUNT);
        }
    }

    private SeedQueueDeterminismTest() {
    }

    private static void addPhase(String name, int concurrency) {
        PHASES.add(name);
        PHASE_CONCURRENCY.put(name, concurrency);
    }

    /**
     * Gives the next queued world one of the test seeds, called on the SeedQueue thread.
     */
    public static LevelInfo overrideLevelInfo(LevelInfo levelInfo) {
        Long seed = PENDING_SEEDS.poll();
        if (seed == null) {
            log("WARNING: no test seed left, a world will be generated with a random seed.");
            return levelInfo;
        }
        LevelInfo info = new LevelInfo(seed, levelInfo.method_3758(), levelInfo.hasStructures(), levelInfo.isHardcore(), levelInfo.getGeneratorType());
        if (levelInfo.allowCommands()) {
            info.enableCommands();
        }
        info.setGeneratorOptions(levelInfo.getGeneratorOptions());
        return info;
    }

    /**
     * Fingerprints every loaded overworld chunk, called on the server thread at the end of {@code prepareWorlds}
     * (before the first tick, which uses unseeded randomness).
     */
    public static void onSpawnAreaGenerated(MinecraftServer server) {
        String phase = currentPhase;
        if (phase == null) {
            return;
        }
        ServerWorld world = server.worlds[0];
        long seed = world.getSeed();
        if (!contains(seed)) {
            return;
        }
        long start = System.currentTimeMillis();
        Map<Long, long[]> fingerprints = new HashMap<>();
        for (Chunk chunk : new ArrayList<>(((ServerChunkProviderAccessor) world.chunkCache).seedQueue$getChunks())) {
            fingerprints.put(chunkKey(chunk.chunkX, chunk.chunkZ), fingerprint(chunk, phase + "/" + seed));
        }
        Map<Long, Map<Long, long[]>> phaseResults = RESULTS.computeIfAbsent(phase, p -> new ConcurrentHashMap<>());
        if (phaseResults.put(seed, fingerprints) != null) {
            log("WARNING: seed " + seed + " was generated twice in phase " + phase + ".");
        }
        log(phase + ": fingerprinted seed " + seed + " (" + fingerprints.size() + " chunks, " + (System.currentTimeMillis() - start) + "ms, on " + Thread.currentThread().getName() + ")");
    }

    private static long[] fingerprint(Chunk chunk, String key) {
        long blocks = FNV_OFFSET;
        for (int y = 0; y < 256; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    blocks = mix(blocks, Block.getIdByBlock(chunk.getBlock(x, y, z)));
                    blocks = mix(blocks, chunk.getBlockData(x, y, z));
                }
            }
        }
        blocks = mix(blocks, chunk.terrainPopulated ? 1 : 0);

        long biomes = FNV_OFFSET;
        for (byte biome : chunk.getBiomeArray()) {
            biomes = mix(biomes, biome);
        }

        List<String> entityList = new ArrayList<>();
        for (List<?> section : chunk.entities) {
            for (Object object : section) {
                Entity entity = (Entity) object;
                entityList.add(entity.getClass().getName() + "@" + Math.round(entity.x * 64) + "," + Math.round(entity.y * 64) + "," + Math.round(entity.z * 64));
            }
        }
        Collections.sort(entityList);

        List<String> blockEntityList = new ArrayList<>();
        for (Object object : chunk.blockEntities.values()) {
            NbtCompound nbt = new NbtCompound();
            ((BlockEntity) object).toNbt(nbt);
            blockEntityList.add(nbt.toString());
        }
        Collections.sort(blockEntityList);

        HISTOGRAMS.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(chunkKey(chunk.chunkX, chunk.chunkZ), blockHistogram(chunk));
        Map<Integer, Integer> biomeIds = new TreeMap<>();
        for (byte biome : chunk.getBiomeArray()) {
            biomeIds.merge(biome & 0xFF, 1, Integer::sum);
        }
        BIOMES.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(chunkKey(chunk.chunkX, chunk.chunkZ), biomeIds);
        ENTITY_LISTS.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(chunkKey(chunk.chunkX, chunk.chunkZ), entityList);

        return new long[]{blocks, biomes, hash(entityList), hash(blockEntityList)};
    }

    /**
     * For diagnosing differences: phase/seed -> chunk position -> block id counts.
     */
    private static final Map<String, Map<Long, Map<Integer, Integer>>> HISTOGRAMS = new ConcurrentHashMap<>();
    private static final Map<String, Map<Long, List<String>>> ENTITY_LISTS = new ConcurrentHashMap<>();
    private static final Map<String, Map<Long, Map<Integer, Integer>>> BIOMES = new ConcurrentHashMap<>();

    private static Map<Integer, Integer> blockHistogram(Chunk chunk) {
        Map<Integer, Integer> histogram = new TreeMap<>();
        for (int y = 0; y < 256; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    histogram.merge(Block.getIdByBlock(chunk.getBlock(x, y, z)), 1, Integer::sum);
                }
            }
        }
        return histogram;
    }

    private static String describeDifference(String expectedPhase, String actualPhase, long seed, long position) {
        Map<Long, Map<Integer, Integer>> expectedHistograms = HISTOGRAMS.get(expectedPhase + "/" + seed);
        Map<Long, Map<Integer, Integer>> actualHistograms = HISTOGRAMS.get(actualPhase + "/" + seed);
        StringBuilder builder = new StringBuilder("biomes").append(BIOMES.getOrDefault(expectedPhase + "/" + seed, Collections.emptyMap()).get(position)).append(" blocks[");
        if (expectedHistograms != null && actualHistograms != null && expectedHistograms.containsKey(position) && actualHistograms.containsKey(position)) {
            Map<Integer, Integer> e = expectedHistograms.get(position);
            Map<Integer, Integer> a = actualHistograms.get(position);
            Set<Integer> ids = new TreeSet<>(e.keySet());
            ids.addAll(a.keySet());
            for (int id : ids) {
                int delta = a.getOrDefault(id, 0) - e.getOrDefault(id, 0);
                if (delta != 0) {
                    builder.append(Block.getById(id).getTranslationKey()).append('(').append(id).append(")").append(delta > 0 ? "+" : "").append(delta).append(' ');
                }
            }
        }
        builder.append("] entities[");
        List<String> e = ENTITY_LISTS.getOrDefault(expectedPhase + "/" + seed, Collections.emptyMap()).getOrDefault(position, Collections.emptyList());
        List<String> a = ENTITY_LISTS.getOrDefault(actualPhase + "/" + seed, Collections.emptyMap()).getOrDefault(position, Collections.emptyList());
        if (!e.equals(a)) {
            builder.append("expected ").append(e).append(" got ").append(a);
        }
        return builder.append(']').toString();
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (stateStart == 0) {
            stateStart = now;
        }
        if (state != State.DONE && now - stateStart > PHASE_TIMEOUT_MS) {
            fail("Timed out in state " + state + " (phase " + currentPhase + ", fingerprinted " + collected() + "/" + SEED_COUNT + ")");
            finish(client, false);
            return;
        }

        switch (state) {
            case WAITING_FOR_TITLE:
                if (client.currentScreen instanceof TitleScreen) {
                    log("Auditing mixins...");
                    MixinEnvironment.getCurrentEnvironment().audit();
                    log("Seeds: " + SEED_COUNT + ", phases: " + PHASES + ", shared IntCache (negative control): " + Boolean.getBoolean("seedqueue.debug.sharedIntCache"));
                    // the first world is created by Atum without SeedQueue (capacity 0),
                    // the first phase only starts once that world has settled so the baseline generates next to an idle world
                    SeedQueue.config.maxCapacity = 0;
                    SeedQueue.config.save();
                    // an unfocused window would pause the played world, the busy phases need it ticking
                    client.options.pauseOnLostFocus = false;
                    Atum.isRunning = true;
                    Atum.loopPrevent2 = true;
                    next(State.FIRST_WORLD);
                    client.setScreen(new TitleScreen());
                }
                break;
            case FIRST_WORLD:
                if (client.world == null || client.field_3805 == null) {
                    stateStart = now;
                } else if (now - stateStart > 5000) {
                    if (client.currentScreen != null) {
                        client.setScreen(null);
                    }
                    configure(PHASES.get(0));
                    SeedQueue.start();
                    next(State.COLLECTING);
                }
                break;
            case COLLECTING:
                if (currentPhase.startsWith("busy") && client.currentScreen != null) {
                    // the player is moved by onServerTick, a pause screen would pause the played world
                    client.setScreen(null);
                }
                if (collected() >= SEED_COUNT) {
                    log(currentPhase + " done in " + (now - stateStart) + "ms, stopping SeedQueue.");
                    Atum.isRunning = false;
                    // SeedQueue.tick() stops the queue right after this method returns
                    next(State.NEXT_PHASE);
                }
                break;
            case NEXT_PHASE:
                if (SeedQueue.isActive() || !SeedQueue.getEntries().isEmpty()) {
                    fail("SeedQueue did not stop after " + currentPhase + "!");
                    finish(client, false);
                    return;
                }
                if (++phaseIndex >= PHASES.size()) {
                    finish(client, compare());
                    return;
                }
                configure(PHASES.get(phaseIndex));
                Atum.isRunning = true;
                SeedQueue.start();
                next(State.COLLECTING);
                break;
            default:
                break;
        }
    }

    private static void configure(String phase) {
        int concurrency = PHASE_CONCURRENCY.get(phase);
        SeedQueue.config.maxCapacity = SEED_COUNT;
        SeedQueue.config.maxConcurrently = concurrency;
        SeedQueue.config.useWall = false;
        SeedQueue.config.save();
        PENDING_SEEDS.clear();
        for (int i = 0; i < SEED_COUNT; i++) {
            PENDING_SEEDS.add(SEEDS[(i + SEED_ORDER_OFFSET) % SEED_COUNT]);
        }
        currentPhase = phase;
        MinecraftClient client = MinecraftClient.getInstance();
        if (phase.startsWith("busy") && client.field_3805 != null) {
            busyTicks = 0;
            busyStartX = client.field_3805.x + 2000.0 * (phase.hashCode() & 7);
            busyStartZ = client.field_3805.z + 3000.0;
        }
        busy = phase.startsWith("busy");
        log("Starting " + phase + " (" + concurrency + " at a time" + (phase.startsWith("busy") ? ", played world busy" : "") + ").");
    }

    /**
     * Compares every phase against the second solo phase.
     * <p>
     * The first solo phase is a warm-up: vanilla 1.7.10 world generation depends on what was generated before in the
     * same session. {@code BigTreeFeature} (one instance per biome, kept for the whole session) only picks its
     * {@code maxHeight} while it is 0 and afterwards only ever lowers it, so the first big oaks of a biome generate
     * differently from later ones. That happens without SeedQueue too, so differences in the warm-up are only reported.
     *
     * @return True if every phase after the warm-up matches the baseline exactly.
     */
    private static boolean compare() {
        String warmup = PHASES.get(0);
        String baseline = PHASES.get(1);
        Map<Long, Map<Long, long[]>> expected = RESULTS.get(baseline);
        boolean passed = true;
        for (String phase : PHASES) {
            if (phase.equals(baseline)) {
                continue;
            }
            Map<Long, Map<Long, long[]>> actual = RESULTS.get(phase);
            int differingChunks = 0;
            int[] differingCategories = new int[CATEGORIES.length];
            for (int i = 0; i < SEED_COUNT; i++) {
                long seed = SEEDS[i];
                Map<Long, long[]> expectedChunks = expected.get(seed);
                Map<Long, long[]> actualChunks = actual.get(seed);
                Set<Long> positions = new TreeSet<>(expectedChunks.keySet());
                positions.addAll(actualChunks.keySet());
                List<String> examples = new ArrayList<>();
                int seedDiffs = 0;
                for (long position : positions) {
                    long[] e = expectedChunks.get(position);
                    long[] a = actualChunks.get(position);
                    List<String> categories = new ArrayList<>();
                    if (e == null || a == null) {
                        categories.add(e == null ? "only in " + phase : "missing in " + phase);
                    } else {
                        for (int c = 0; c < CATEGORIES.length; c++) {
                            if (e[c] != a[c]) {
                                categories.add(CATEGORIES[c]);
                                differingCategories[c]++;
                            }
                        }
                    }
                    if (!categories.isEmpty()) {
                        seedDiffs++;
                        if (examples.size() < (Boolean.getBoolean("seedqueue.autotest.allDiffs") ? Integer.MAX_VALUE : 3)) {
                            examples.add("chunk " + (int) (position >> 32) + "," + (int) position + " " + categories + " " + describeDifference(baseline, phase, seed, position));
                        }
                    }
                }
                differingChunks += seedDiffs;
                log(String.format("%-12s seed %-20d %4d chunks, %s", phase, seed, positions.size(), seedDiffs == 0 ? "identical" : seedDiffs + " DIFFERENT, e.g.\n    " + String.join("\n    ", examples)));
            }
            StringBuilder categorySummary = new StringBuilder();
            for (int c = 0; c < CATEGORIES.length; c++) {
                categorySummary.append(c == 0 ? "" : ", ").append(CATEGORIES[c]).append(": ").append(differingCategories[c]);
            }
            log(phase + " vs " + baseline + ": " + (differingChunks == 0 ? "IDENTICAL" : differingChunks + " differing chunks (" + categorySummary + ")"));
            if (differingChunks != 0) {
                if (phase.equals(warmup)) {
                    log("NOTE: the warm-up differs from the baseline. This is vanilla behaviour (generation depends on earlier worlds of the session, see BigTreeFeature), not a SeedQueue race.");
                } else {
                    passed = false;
                    fail(phase + " differs from " + baseline);
                }
            }
        }
        return passed;
    }

    private static int collected() {
        Map<Long, Map<Long, long[]>> phaseResults = RESULTS.get(currentPhase);
        return phaseResults == null ? 0 : phaseResults.size();
    }

    private static boolean contains(long seed) {
        for (int i = 0; i < SEED_COUNT; i++) {
            if (SEEDS[i] == seed) {
                return true;
            }
        }
        return false;
    }

    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private static long mix(long hash, int value) {
        for (int i = 0; i < 4; i++) {
            hash ^= (value >>> (i * 8)) & 0xFF;
            hash *= FNV_PRIME;
        }
        return hash;
    }

    private static long hash(List<String> strings) {
        long hash = FNV_OFFSET;
        for (String string : strings) {
            for (int i = 0; i < string.length(); i++) {
                hash = mix(hash, string.charAt(i));
            }
            hash = mix(hash, 0);
        }
        return hash;
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    private static void finish(MinecraftClient client, boolean passed) {
        state = State.DONE;
        currentPhase = null;
        log(passed ? "PASSED" : "FAILED");
        client.scheduleStop();
    }

    private static void next(State next) {
        state = next;
        stateStart = System.currentTimeMillis();
    }

    private static void fail(String message) {
        SeedQueue.LOGGER.error("SeedQueue-Determinism | FAIL: {}", message);
    }

    private static void log(String message) {
        SeedQueue.LOGGER.info("SeedQueue-Determinism | {}", message);
    }

    public static boolean isDone() {
        return state == State.DONE;
    }

    private enum State {
        WAITING_FOR_TITLE,
        FIRST_WORLD,
        COLLECTING,
        NEXT_PHASE,
        DONE
    }
}
