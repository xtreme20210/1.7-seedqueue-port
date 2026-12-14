package me.contaria.seedqueue;

import me.contaria.seedqueue.debug.SeedQueueAutoTest;
import me.contaria.seedqueue.debug.SeedQueueDeterminismTest;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.voidxwalker.autoreset.Atum;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.LiteralText;
import net.minecraft.world.SaveHandler;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.level.LevelProperties;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;

public class SeedQueue implements ClientModInitializer {
    public static final Logger LOGGER = LogManager.getLogger("SeedQueue");
    public static final String VERSION = FabricLoader.getInstance().getModContainer("seedqueue").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    private static final Object LOCK = new Object();

    public static SeedQueueConfig config;

    private static final Queue<Runnable> CLIENT_TASKS = new LinkedBlockingQueue<>();

    private static final Queue<SeedQueueEntry> SEED_QUEUE = new LinkedBlockingQueue<>();
    private static SeedQueueThread thread;

    /**
     * The entry currently being loaded by the client, see {@code MinecraftClientMixin}.
     */
    @Nullable
    public static SeedQueueEntry currentEntry;

    @Override
    public void onInitializeClient() {
        config = SeedQueueConfig.load();
    }

    /**
     * Polls a new {@link SeedQueueEntry} from the queue and plays it.
     *
     * @return True if a new {@link SeedQueueEntry} was successfully loaded.
     */
    public static boolean playEntry() {
        ensureOnClientThread("load a SeedQueueEntry");
        synchronized (LOCK) {
            currentEntry = SEED_QUEUE.poll();
        }
        if (currentEntry == null) {
            return false;
        }
        ping();
        play();
        return true;
    }

    /**
     * Removes the given {@link SeedQueueEntry} from the queue and plays it.
     */
    public static void playEntry(@NotNull SeedQueueEntry entry) {
        ensureOnClientThread("load a SeedQueueEntry");
        synchronized (LOCK) {
            if (!SEED_QUEUE.remove(entry)) {
                throw new IllegalStateException("SeedQueue selectedEntry is not part of the queue!");
            }
            currentEntry = entry;
        }
        ping();
        play();
    }

    /**
     * Plays the {@link SeedQueue#currentEntry} and sets it back to {@code null} after.
     * <p>
     * This goes through the vanilla {@link MinecraftClient#startIntegratedServer} so other mods' hooks still run,
     * {@code MinecraftClientMixin} swaps in the already running server.
     */
    private static void play() {
        SeedQueueEntry entry = currentEntry;
        if (entry == null) {
            throw new IllegalStateException("Tried to play a SeedQueueEntry but currentEntry is null!");
        }
        LOGGER.info("Loading \"{}\"...", entry.getWorldName());
        try {
            MinecraftClient.getInstance().startIntegratedServer(entry.getWorldName(), entry.getLevelName(), entry.getLevelInfo());
        } finally {
            currentEntry = null;
        }
    }

    /**
     * Creates the integrated server for a queued world. Called on the {@link SeedQueueThread} instead of
     * {@link MinecraftClient#startIntegratedServer} (see {@code MinecraftClientMixin#createQueuedServer}).
     * <p>
     * This is the first half of the vanilla method: it writes level.dat and starts the server thread,
     * but it does not disconnect the current world, run {@link System#gc}, or join the world.
     */
    public static void createQueuedServer(MinecraftClient client, String worldName, String levelName, LevelInfo levelInfo) {
        if (!inQueue()) {
            throw new IllegalStateException("Tried to create a queued server off the SeedQueue thread!");
        }
        if (SeedQueueDeterminismTest.ENABLED && levelInfo != null) {
            levelInfo = SeedQueueDeterminismTest.overrideLevelInfo(levelInfo);
        }
        SaveHandler saveHandler = client.getCurrentSave().createSaveHandler(worldName, false);
        LevelProperties levelProperties = saveHandler.getLevelProperties();
        if (levelProperties == null && levelInfo != null) {
            levelProperties = new LevelProperties(levelInfo, worldName);
            saveHandler.saveWorld(levelProperties);
        }
        if (levelInfo == null) {
            if (levelProperties == null) {
                throw new SeedQueueException("Failed to read level data of \"" + worldName + "\"!");
            }
            levelInfo = new LevelInfo(levelProperties);
        }

        IntegratedServer server = new IntegratedServer(client, worldName, levelName, levelInfo);
        // the entry is created before the server thread starts, so the server always knows it's in queue
        SeedQueueEntry entry = new SeedQueueEntry(server, worldName, levelName, levelInfo);
        server.startServerThread();
        add(entry);
        ((SeedQueueThread) Thread.currentThread()).onEntryCreated();
        LOGGER.info("Queued \"{}\".", worldName);
    }

    /**
     * Traverses the queue in order and returns the first {@link SeedQueueEntry} matching the {@link Predicate}.
     */
    public static Optional<SeedQueueEntry> getEntryMatching(Predicate<SeedQueueEntry> predicate) {
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (predicate.test(entry)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    /**
     * Adds the given {@link SeedQueueEntry} to the queue.
     */
    public static void add(SeedQueueEntry entry) {
        synchronized (LOCK) {
            if (SEED_QUEUE.contains(entry)) {
                throw new IllegalArgumentException("Tried to add a SeedQueueEntry that is already in queue!");
            }
            SEED_QUEUE.add(Objects.requireNonNull(entry));
        }
        ping();
    }

    /**
     * Discards the given {@link SeedQueueEntry} and removes it from the queue.
     */
    public static void discard(SeedQueueEntry entry) {
        entry.discard();
        synchronized (LOCK) {
            if (!SEED_QUEUE.remove(entry)) {
                throw new IllegalArgumentException("Tried to discard a SeedQueueEntry that is not currently in queue!");
            }
        }
        ping();
    }

    /**
     * @return If the {@link SeedQueueThread} should launch another {@link SeedQueueEntry}.
     */
    public static boolean shouldGenerate() {
        synchronized (LOCK) {
            return getGeneratingCount() < getMaxGeneratingCount() && !isFull();
        }
    }

    /**
     * @return If the queue is filled to capacity.
     */
    public static boolean isFull() {
        return SEED_QUEUE.size() >= config.maxCapacity;
    }

    /**
     * @return If all {@link SeedQueueEntry} have reached the {@link SeedQueueConfig#maxWorldGenerationPercentage}.
     */
    public static boolean allMaxWorldGenerationReached() {
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (!entry.isMaxWorldGenerationReached() && !entry.isLocked()) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return If all currently generating {@link SeedQueueEntry} are not locked.
     */
    public static boolean noLockedRemaining() {
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (entry.isLocked() && !entry.isReady()) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return If the {@link SeedQueueThread} should unpause a {@link SeedQueueEntry} that was previously scheduled to pause.
     */
    public static boolean shouldResumeGenerating() {
        synchronized (LOCK) {
            return getGeneratingCount() < getMaxGeneratingCount();
        }
    }

    /**
     * @return If the {@link SeedQueueThread} should unpause a {@link SeedQueueEntry} that was previously scheduled to pause
     * (after the queue is filled).
     */
    public static boolean shouldResumeAfterQueueFull() {
        synchronized (LOCK) {
            return config.resumeOnFilledQueue && isFull() && allMaxWorldGenerationReached();
        }
    }

    /**
     * @return If the {@link SeedQueueThread} should actively schedule a {@link SeedQueueEntry} to be paused.
     */
    public static boolean shouldPauseGenerating() {
        synchronized (LOCK) {
            return getGeneratingCount(true) > getMaxGeneratingCount();
        }
    }

    private static long getGeneratingCount() {
        return getGeneratingCount(false);
    }

    /**
     * Counts the amount of {@link SeedQueueEntry}'s in the queue that are currently unpaused.
     * If the Wall Screen is disabled it will also count the main server if it is still generating.
     */
    private static long getGeneratingCount(boolean treatScheduledAsPaused) {
        long count = 0;
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (!(entry.isPaused() || (treatScheduledAsPaused && entry.isScheduledToPause()))) {
                count++;
            }
        }

        // add 1 when not using wall and the main world is currently generating
        IntegratedServer currentServer = MinecraftClient.getInstance().getServer();
        if (!config.shouldUseWall() && (currentServer == null || !currentServer.isLoading())) {
            count++;
        }
        return count;
    }

    private static int getMaxGeneratingCount() {
        return isOnWall() ? config.maxConcurrently_onWall : config.maxConcurrently;
    }

    /**
     * Starts a new SeedQueue session, launching a new {@link SeedQueueThread}.
     * <p>
     * This method may only be called from the Render Thread and when SeedQueue is not currently active!
     */
    public static void start() {
        ensureOnClientThread("start SeedQueue");

        synchronized (LOCK) {
            if (thread != null) {
                throw new IllegalStateException("Tried to start SeedQueue but a queue is already active!");
            }

            LOGGER.info("Reloading SeedQueue Config...");
            config = SeedQueueConfig.load();

            if (!shouldStart()) {
                return;
            }

            LOGGER.info("Starting SeedQueue v{} (capacity: {}, concurrently: {}, wall: {})...", VERSION, config.maxCapacity, config.maxConcurrently, config.shouldUseWall());
            thread = new SeedQueueThread();
            thread.start();
        }
    }

    private static boolean shouldStart() {
        return config.maxCapacity > 0 && (config.maxConcurrently > 0 || config.shouldUseWall());
    }

    /**
     * If SeedQueue is active, stops the current SeedQueue session.
     * This stops the active {@link SeedQueueThread} and clears the queue.
     * <p>
     * This method may only be called from the Render Thread!
     */
    public static void stop() {
        ensureOnClientThread("stop SeedQueue");

        if (thread == null) {
            return;
        }

        LOGGER.info("Stopping SeedQueue...");

        thread.stopQueue();
        thread.ping();
        try {
            thread.join();
        } catch (InterruptedException e) {
            throw new RuntimeException("Failed to stop SeedQueue Thread!", e);
        }
        thread = null;

        clear();
    }

    /**
     * Clears the queue and discards all the active {@link SeedQueueEntry}'s.
     */
    private static void clear() {
        LOGGER.info("Clearing SeedQueue...");

        synchronized (LOCK) {
            if (currentEntry != null && !currentEntry.isLoaded()) {
                currentEntry.discard();
            }
            currentEntry = null;
        }

        SEED_QUEUE.forEach(SeedQueueEntry::discard);

        MinecraftClient client = MinecraftClient.getInstance();
        boolean showProgress = client.world == null && client.loadingScreenRenderer != null;
        if (showProgress) {
            client.loadingScreenRenderer.setTitle("Clearing SeedQueue...");
        }
        while (!SEED_QUEUE.isEmpty()) {
            SEED_QUEUE.removeIf(entry -> ((SQMinecraftServer) entry.getServer()).seedQueue$isStopped());
            if (showProgress) {
                client.loadingScreenRenderer.setTask(SEED_QUEUE.size() + " worlds remaining");
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        System.gc();
    }

    /**
     * @return True if there is a running {@link SeedQueueThread}.
     */
    public static boolean isActive() {
        return thread != null;
    }

    /**
     * @return True if currently on the {@link SeedQueueThread}.
     */
    public static boolean inQueue() {
        return Thread.currentThread() instanceof SeedQueueThread;
    }

    /**
     * @return True if currently on the Wall Screen.
     */
    public static boolean isOnWall() {
        return MinecraftClient.getInstance().currentScreen instanceof SeedQueueWallScreen;
    }

    /**
     * @return True if currently running a benchmark on the Wall Screen.
     */
    public static boolean isBenchmarking() {
        Screen screen = MinecraftClient.getInstance().currentScreen;
        return screen instanceof SeedQueueWallScreen && ((SeedQueueWallScreen) screen).isBenchmarking();
    }

    /**
     * Called every client tick, stops SeedQueue when Atum stops resetting.
     * 1.7.10 Atum has no stop method to hook, it only sets {@link Atum#isRunning} to false.
     */
    public static void tick() {
        SeedQueueAutoTest.tick();
        if (isActive() && !Atum.isRunning) {
            stop();
        }
    }

    /**
     * Pings the currently active {@link SeedQueueThread}.
     */
    public static void ping() {
        SeedQueueThread thread = SeedQueue.thread;
        if (thread != null) {
            thread.ping();
        }
    }

    /**
     * @return A mutable copy of the queue.
     */
    public static List<SeedQueueEntry> getEntries() {
        return new ArrayList<>(SEED_QUEUE);
    }

    /**
     * @return The {@link SeedQueueEntry} of the given server if it is still in queue.
     */
    public static Optional<SeedQueueEntry> getEntry(IntegratedServer server) {
        return Optional.ofNullable(((SQMinecraftServer) server).seedQueue$getEntry());
    }

    /**
     * Schedules the given {@link Runnable} to be run on the client thread.
     */
    public static void scheduleTaskOnClientThread(Runnable runnable) {
        CLIENT_TASKS.add(runnable);
    }

    public static void runClientThreadTasks() {
        Runnable runnable;
        while ((runnable = CLIENT_TASKS.poll()) != null) {
            runnable.run();
        }
    }

    /**
     * Shows a message to the player. 1.7.10 has no toasts, so this uses chat when in a world and the log otherwise.
     */
    public static void showMessage(String message) {
        LOGGER.warn(message);
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null && client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(new LiteralText("[SeedQueue] " + message));
        }
    }

    /**
     * @return A {@link List} of debug information to add to the F3 screen when SeedQueue is active.
     */
    public static List<String> getDebugText() {
        List<String> debugText = new ArrayList<>();
        debugText.add("SeedQueue v" + VERSION);
        debugText.add("E: " + SEED_QUEUE.size() + "/" + config.maxCapacity
                + ", C: " + config.maxConcurrently + (config.shouldUseWall() ? " | " + config.maxConcurrently_onWall : "")
                + ", M: " + config.maxWorldGenerationPercentage + "%");
        return debugText;
    }

    private static void ensureOnClientThread(String action) {
        if (!MinecraftClient.getInstance().method_6640()) {
            throw new IllegalStateException("Tried to " + action + " off-thread!");
        }
    }
}
