package me.contaria.seedqueue;

import me.contaria.seedqueue.compat.SeedQueuePreviewFrameBuffer;
import me.contaria.seedqueue.debug.SeedQueueAutoTest;
import me.contaria.seedqueue.debug.SeedQueueSystemInfo;
import me.contaria.seedqueue.debug.SeedQueueWatchdog;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.voidxwalker.autoreset.Atum;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.LiteralText;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;

/**
 * Ported from 1.8.9 SeedQueue. Differences for 1.7.10 are marked as such.
 */
public class SeedQueue implements ClientModInitializer {
    public static final Logger LOGGER = LogManager.getLogger("SeedQueue");
    private static final String VERSION = FabricLoader.getInstance().getModContainer("seedqueue").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    private static final Object LOCK = new Object();

    public static SeedQueueConfig config;

    private static final Queue<SeedQueueEntry> SEED_QUEUE = new LinkedBlockingQueue<>();
    private static SeedQueueThread thread;

    public static SeedQueueEntry currentEntry;

    @Override
    public void onInitializeClient() {
        LOGGER.info("Initializing SeedQueue for 1.7.10");
        config = SeedQueueConfig.load();
    }

    /**
     * Polls a new {@link SeedQueueEntry} from the queue and loads it.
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
     * Removes the given {@link SeedQueueEntry} from the queue and loads it.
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
     * Loads the {@link SeedQueue#currentEntry} and sets it back to {@code null} after.
     */
    private static void play() {
        ensureOnClientThread("play a SeedQueueEntry");
        if (currentEntry == null) {
            throw new IllegalStateException("Tried to play a SeedQueueEntry but currentEntry is null!");
        }
        MinecraftClient.getInstance().setScreen(new ProgressScreen() {
            @Override
            protected void keyPressed(char id, int code) {
            }
        });
        MinecraftClient.getInstance().startIntegratedServer(
                currentEntry.getWorldName(),
                currentEntry.getLevelName(),
                currentEntry.getLevelInfo()
        );
        currentEntry = null;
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
     * @return True if any {@link SeedQueueEntry} matches the given {@link Predicate}.
     */
    public static boolean hasEntryMatching(Predicate<SeedQueueEntry> predicate) {
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (predicate.test(entry)) {
                return true;
            }
        }
        return false;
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
     * @return If the {@link SeedQueueThread} should unpause a {@link SeedQueueEntry} that was previously scheduled to pause.
     */
    public static boolean shouldResumeGenerating() {
        synchronized (LOCK) {
            return getGeneratingCount() < getMaxGeneratingCount();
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
     * Counts the amount of {@link SeedQueueEntry}'s in the queue that are currently unpaused,
     * and the main server if it is still generating.
     */
    private static long getGeneratingCount(boolean treatScheduledAsPaused) {
        long count = 0;
        for (SeedQueueEntry entry : SEED_QUEUE) {
            if (!(entry.isPaused() || (treatScheduledAsPaused && entry.isScheduledToPause()))) {
                count++;
            }
        }

        // 1.8.9 SeedQueue always counts the main server here, even on the Wall Screen, where there is none
        // (the client's server is null), so with maxConcurrently_onWall = 1 nothing would generate on the Wall.
        // Like 1.16 SeedQueue, only count it when the Wall Screen isn't used.
        MinecraftServer currentServer = MinecraftClient.getInstance().getServer();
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

            SeedQueueSystemInfo.logConfigSettings();
            LOGGER.info("Starting SeedQueue...");
            thread = new SeedQueueThread();
            thread.start();
            SeedQueueWatchdog.start();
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

        SeedQueueWatchdog.stop();

        clear();
    }

    /**
     * Clears the queue and discards all the active {@link SeedQueueEntry}'s.
     * Also clears any other resources like caches and the Wall Screen WorldRenderers.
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
        while (!SEED_QUEUE.isEmpty()) {
            SEED_QUEUE.removeIf(entry -> {
                Thread serverThread = ((SQMinecraftServer) entry.getServer()).seedQueue$getThread();
                return serverThread == null || !serverThread.isAlive();
            });
        }

        SeedQueueWallScreen.clearWorldRenderers();
        SeedQueuePreviewFrameBuffer.clearFramebufferPool();
        System.gc();
    }

    /**
     * 1.7.10: called every client tick. 1.7.10 Atum has no stop method to hook (1.8.9 SeedQueue stops in
     * Atum#stopRunning), it only sets {@link Atum#isRunning} to false, so SeedQueue stops once it notices that.
     */
    public static void tick() {
        SeedQueueAutoTest.tick();
        if (isActive() && !Atum.isRunning) {
            stop();
        }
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

    public static SeedQueueThread getThread() {
        return thread;
    }

    /**
     * 1.7.10: shows a message in chat, or only logs it outside of a world (1.8.9 SeedQueue uses toasts, which 1.7.10 doesn't have).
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
        debugText.add("");
        debugText.add("SeedQueue v" + VERSION);
        debugText.add(String.join(", ",
                "E: " + SEED_QUEUE.size() + "/" + SeedQueue.config.maxCapacity,
                "C: " + SeedQueue.config.maxConcurrently + (SeedQueue.config.shouldUseWall() ? " | " + SeedQueue.config.maxConcurrently_onWall : "")
        ));
        return debugText;
    }

    private static void ensureOnClientThread(String action) {
        if (!MinecraftClient.getInstance().method_6640()) {
            throw new RuntimeException("Tried to " + action + " off-thread!");
        }
    }
}
