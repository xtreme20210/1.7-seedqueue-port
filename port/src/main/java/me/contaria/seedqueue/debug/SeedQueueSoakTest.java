package me.contaria.seedqueue.debug;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.gui.wall.Layout;
import me.contaria.seedqueue.gui.wall.SeedQueuePreview;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.interfaces.SQMinecraftServer;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.server.MinecraftServer;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Development-only long session test, enabled with {@code -Dseedqueue.autotest.mode=soak}.
 * <p>
 * Phase 1 plays {@code seedqueue.autotest.soakPlays} worlds in background mode (join, reset), phase 2 resets
 * {@code seedqueue.autotest.soakWallResets} worlds on a 2x2 Wall with reset all. Every queued server is tracked with a
 * {@link WeakReference}. At every measurement the test runs the garbage collector and reports how many servers that
 * have stopped are still in memory (a leak keeps them reachable), the used heap and the live threads.
 * At the end the game is closed with a full queue, which must shut down cleanly.
 */
public final class SeedQueueSoakTest {
    public static final boolean ENABLED = SeedQueueAutoTest.ENABLED && "soak".equals(System.getProperty("seedqueue.autotest.mode"));
    private static final int PLAYS = Integer.getInteger("seedqueue.autotest.soakPlays", 100);
    private static final int WALL_RESETS = Integer.getInteger("seedqueue.autotest.soakWallResets", 300);
    private static final long STATE_TIMEOUT_MS = 120_000;
    private static final int PLAY_INTERVAL = Math.max(5, PLAYS / 4);
    private static final int WALL_INTERVAL = Math.max(10, WALL_RESETS / 6);

    private static final List<WeakReference<MinecraftServer>> SERVERS = new ArrayList<>();

    private static State state = State.WAITING_FOR_TITLE;
    private static long stateStart;
    private static long filledSince;
    private static Atum.HotkeyState lastHotkeyState;
    private static int plays;
    private static int wallResets;
    private static int nextMeasurement;
    private static boolean failed;
    private static final List<long[]> MEASUREMENTS = new ArrayList<>();
    private static final java.util.Set<String> STACK_DUMPED = new java.util.HashSet<>();

    private SeedQueueSoakTest() {
    }

    /**
     * Called for every queued server when it is created.
     */
    public static synchronized void track(MinecraftServer server) {
        SERVERS.add(new WeakReference<>(server));
    }

    public static boolean isDone() {
        return state == State.DONE;
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (stateStart == 0) {
            stateStart = now;
        }
        if (state != State.DONE && state != State.CLOSING && now - stateStart > STATE_TIMEOUT_MS) {
            fail("Timed out in state " + state + " (plays " + plays + ", wall resets " + wallResets + ", hotkey state " + Atum.hotkeyState + ", hotkey pressed " + Atum.hotkeyPressed + ", screen " + client.currentScreen + ", world " + client.world + ")");
            finish(client);
            return;
        }
        if (Atum.hotkeyState != lastHotkeyState) {
            if (Boolean.getBoolean("seedqueue.autotest.soakVerbose")) {
                log("  hotkey state " + lastHotkeyState + " -> " + Atum.hotkeyState + " (plays " + plays + ", screen " + (client.currentScreen == null ? null : client.currentScreen.getClass().getSimpleName()) + ")");
            }
            lastHotkeyState = Atum.hotkeyState;
        }
        SeedQueueWallScreen wall = client.currentScreen instanceof SeedQueueWallScreen ? (SeedQueueWallScreen) client.currentScreen : null;

        switch (state) {
            case WAITING_FOR_TITLE:
                if (client.currentScreen instanceof TitleScreen) {
                    MixinEnvironment.getCurrentEnvironment().audit();
                    SeedQueue.config.maxCapacity = 8;
                    SeedQueue.config.maxConcurrently = 2;
                    SeedQueue.config.maxConcurrently_onWall = 4;
                    SeedQueue.config.useWall = false;
                    SeedQueue.config.rows = 2;
                    SeedQueue.config.columns = 2;
                    SeedQueue.config.save();
                    client.options.pauseOnLostFocus = false;
                    log("Plays: " + PLAYS + ", wall resets: " + WALL_RESETS + ", max heap: " + Runtime.getRuntime().maxMemory() / 1024 / 1024 + "MB, BigTreeFeature world cleared (memory patch): " + Boolean.getBoolean("seedqueue.debug.clearBigTreeWorld"));
                    Atum.isRunning = true;
                    Atum.loopPrevent2 = true;
                    next(State.PLAYING);
                    client.setScreen(new TitleScreen());
                }
                break;
            case PLAYING:
                if (inWorld(client) && Atum.hotkeyState == Atum.HotkeyState.INSIDE_WORLD) {
                    if (plays >= nextMeasurement) {
                        measure("after " + plays + " plays");
                        nextMeasurement += PLAY_INTERVAL;
                    }
                    if (plays >= PLAYS) {
                        log("Switching to the Wall.");
                        SeedQueue.config.useWall = true;
                        measure("after " + plays + " plays");
                        nextMeasurement = WALL_INTERVAL;
                        Atum.hotkeyPressed = true;
                        next(State.WALL);
                        break;
                    }
                    // reset as soon as the next world is ready, like a runner resetting a bad seed
                    if (SeedQueue.getEntryMatching(SeedQueueEntry::isReady).isPresent()) {
                        plays++;
                        Atum.hotkeyPressed = true;
                        next(State.PLAYING_RESET);
                    }
                }
                break;
            case PLAYING_RESET:
                if (client.currentScreen != null || !inWorld(client)) {
                    next(State.PLAYING);
                }
                break;
            case WALL:
                if (wall == null || !mainFilled(wall)) {
                    filledSince = 0;
                    break;
                }
                if (filledSince == 0) {
                    filledSince = now;
                    break;
                }
                if (now - filledSince < 300) {
                    // reset cooldown
                    break;
                }
                filledSince = 0;
                Layout.Pos pos = wall.getLayout().main.getPos(0);
                int before = SeedQueue.getEntries().size();
                wall.onKey(Keyboard.KEY_T, pos.x + 1, pos.y + 1);
                wallResets += Math.max(0, before - SeedQueue.getEntries().size());
                stateStart = now;
                if (wallResets >= nextMeasurement) {
                    measure("after " + wallResets + " wall resets");
                    nextMeasurement += WALL_INTERVAL;
                }
                if (wallResets >= WALL_RESETS) {
                    measure("after " + wallResets + " wall resets");
                    evaluate();
                    next(State.WAIT_FOR_FULL_QUEUE);
                }
                break;
            case WAIT_FOR_FULL_QUEUE:
                // close the game while the queue is full and worlds are generating
                if (SeedQueue.getEntries().size() >= SeedQueue.config.maxCapacity - 1) {
                    log("Closing the game with a full queue (" + SeedQueue.getEntries().size() + " worlds).");
                    next(State.CLOSING);
                    client.scheduleStop();
                }
                break;
            default:
                break;
        }
    }

    private static void measure(String label) {
        for (int i = 0; i < 3; i++) {
            System.gc();
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024;
        int tracked;
        int retainedStopped = 0;
        int alive = 0;
        int stopping = 0;
        synchronized (SeedQueueSoakTest.class) {
            tracked = SERVERS.size();
            for (WeakReference<MinecraftServer> reference : SERVERS) {
                MinecraftServer server = reference.get();
                if (server == null) {
                    continue;
                }
                if (((SQMinecraftServer) server).seedQueue$isStopped()) {
                    retainedStopped++;
                } else {
                    alive++;
                    if (!server.isRunning()) {
                        // told to stop, but its thread has not finished stopping yet
                        stopping++;
                    }
                }
            }
        }
        int threads = 0;
        int serverThreads = 0;
        int snooperThreads = 0;
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (!thread.isAlive()) {
                continue;
            }
            threads++;
            if (thread.getName().startsWith("Server thread")) {
                serverThreads++;
            } else if (thread.getName().startsWith("Snooper Timer")) {
                snooperThreads++;
            }
        }
        MEASUREMENTS.add(new long[]{usedMb, retainedStopped, threads, stopping});
        if (Boolean.getBoolean("seedqueue.autotest.soakVerbose")) {
            // which servers are still running, and what they are
            MinecraftServer current = MinecraftClient.getInstance().getServer();
            List<String> running = new ArrayList<>();
            synchronized (SeedQueueSoakTest.class) {
                for (WeakReference<MinecraftServer> reference : SERVERS) {
                    MinecraftServer server = reference.get();
                    if (server == null || ((SQMinecraftServer) server).seedQueue$isStopped()) {
                        continue;
                    }
                    Thread thread = ((SQMinecraftServer) server).seedQueue$getThread();
                    boolean queued = false;
                    for (SeedQueueEntry entry : SeedQueue.getEntries()) {
                        queued |= entry.getServer() == server;
                    }
                    running.add(server.getLevelName() + (server == current ? " [played]" : queued ? " [queued]" : " [NOT QUEUED/PLAYED]")
                            + " running=" + server.isRunning() + " thread=" + (thread == null ? "none" : thread.getState()));
                    if (server != current && !queued && thread != null && STACK_DUMPED.add(server.getLevelName())) {
                        StringBuilder stack = new StringBuilder("  orphaned server " + server.getLevelName() + " is at:");
                        StackTraceElement[] elements = thread.getStackTrace();
                        for (int i = 0; i < Math.min(14, elements.length); i++) {
                            stack.append("\n      at ").append(elements[i]);
                        }
                        log(stack.toString());
                    }
                }
            }
            log("  running servers: " + running);
        }
        log(String.format("%-22s heap %4dMB | servers created %4d, running %2d (stopping %2d), stopped but still in memory %3d | threads %3d (server %2d, snooper %d)",
                label, usedMb, tracked, alive, stopping, retainedStopped, threads, serverThreads, snooperThreads));
    }

    /**
     * A leak that grows with the number of worlds shows as growth between the middle and the end of the session.
     */
    private static void evaluate() {
        long[] middle = MEASUREMENTS.get(MEASUREMENTS.size() / 2);
        long[] last = MEASUREMENTS.get(MEASUREMENTS.size() - 1);
        log("From the middle to the end of the session: heap " + middle[0] + "MB -> " + last[0] + "MB, stopped servers in memory " + middle[1] + " -> " + last[1] + ", threads " + middle[2] + " -> " + last[2]);
        if (last[1] > middle[1] + 5) {
            fail("stopped servers keep accumulating in memory");
        }
        if (last[2] > middle[2] + 10) {
            fail("threads keep accumulating");
        }
        // a stopping server saves its chunks, which takes a few seconds; one that never finishes keeps all of its memory
        long deadline = System.currentTimeMillis() + 30000;
        int stopping = countStopping();
        while (stopping > 0 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            stopping = countStopping();
        }
        log(last[3] + " servers were stopping at the last measurement, " + stopping + " still stopping after waiting up to 30s");
        if (stopping > 0) {
            fail(stopping + " servers never finish stopping");
        }
        log(failed ? "FAILED" : "PASSED");
    }

    private static int countStopping() {
        int stopping = 0;
        synchronized (SeedQueueSoakTest.class) {
            for (WeakReference<MinecraftServer> reference : SERVERS) {
                MinecraftServer server = reference.get();
                if (server != null && !((SQMinecraftServer) server).seedQueue$isStopped() && !server.isRunning()) {
                    stopping++;
                }
            }
        }
        return stopping;
    }

    private static boolean inWorld(MinecraftClient client) {
        return client.world != null && client.field_3805 != null && client.getServer() != null && client.getServer().isLoading() && client.currentScreen == null;
    }

    private static boolean mainFilled(SeedQueueWallScreen wall) {
        for (int i = 0; i < wall.getLayout().main.size(); i++) {
            SeedQueuePreview preview = wall.getMainPreview(i);
            if (preview == null || !preview.areInteractionsAllowed()) {
                return false;
            }
        }
        return true;
    }

    private static void finish(MinecraftClient client) {
        state = State.DONE;
        log(failed ? "FAILED" : "PASSED");
        client.scheduleStop();
    }

    private static void next(State next) {
        state = next;
        stateStart = System.currentTimeMillis();
    }

    private static void fail(String message) {
        failed = true;
        SeedQueue.LOGGER.error("SeedQueue-SoakTest | FAIL: {}", message);
    }

    private static void log(String message) {
        SeedQueue.LOGGER.info("SeedQueue-SoakTest | {}", message);
    }

    private enum State {
        WAITING_FOR_TITLE,
        PLAYING,
        PLAYING_RESET,
        WALL,
        WAIT_FOR_FULL_QUEUE,
        CLOSING,
        DONE
    }
}
