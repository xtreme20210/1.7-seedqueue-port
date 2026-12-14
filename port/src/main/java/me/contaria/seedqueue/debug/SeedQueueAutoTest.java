package me.contaria.seedqueue.debug;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.MixinEnvironment;

/**
 * Development-only end-to-end test, enabled with {@code -Dseedqueue.autotest=true}.
 * <p>
 * Audits all mixins, starts Atum, waits until the queue has worlds ready, resets a few times
 * (like pressing Atum's hotkey) and checks that the played server is the one the game uses, then quits.
 * Progress is logged with the prefix "SeedQueue-AutoTest".
 */
public final class SeedQueueAutoTest {
    public static final boolean ENABLED = Boolean.getBoolean("seedqueue.autotest");
    private static final int RESETS = Integer.getInteger("seedqueue.autotest.resets", 3);
    private static final long TIMEOUT_MS = 240_000;

    private static volatile State state = State.WAITING_FOR_TITLE;
    private static long stateStart;
    private static int resets;
    private static long resetStart;
    private static boolean failed;

    private SeedQueueAutoTest() {
    }

    public static void tick() {
        if (!ENABLED) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (stateStart == 0) {
            stateStart = now;
            startWatchdog();
        }
        if (SeedQueueSoakTest.ENABLED) {
            SeedQueueSoakTest.tick();
            return;
        }
        if (SeedQueueSurfaceRaceTest.ENABLED) {
            SeedQueueSurfaceRaceTest.tick();
            return;
        }
        if (SeedQueueWallTest.ENABLED) {
            SeedQueueWallTest.tick();
            return;
        }
        if (SeedQueueDeterminismTest.ENABLED) {
            SeedQueueDeterminismTest.tick();
            return;
        }
        if (state != State.DONE && now - stateStart > TIMEOUT_MS) {
            fail("Timed out in state " + state);
            finish(client);
            return;
        }

        switch (state) {
            case WAITING_FOR_TITLE:
                if (client.currentScreen instanceof TitleScreen) {
                    log("Auditing mixins...");
                    MixinEnvironment.getCurrentEnvironment().audit();
                    log("Mixin audit done. Starting Atum.");
                    SeedQueue.config.maxCapacity = Integer.getInteger("seedqueue.autotest.capacity", 3);
                    SeedQueue.config.maxConcurrently = Integer.getInteger("seedqueue.autotest.concurrently", 2);
                    SeedQueue.config.useWall = false;
                    SeedQueue.config.save();
                    Atum.isRunning = true;
                    Atum.loopPrevent2 = true;
                    next(State.FIRST_WORLD);
                    client.setScreen(new TitleScreen());
                }
                break;
            case FIRST_WORLD:
                if (client.world != null && client.field_3805 != null) {
                    log("Joined first world. SeedQueue active: " + SeedQueue.isActive());
                    if (!SeedQueue.isActive()) {
                        fail("SeedQueue did not start after the first world!");
                    }
                    checkServer(client);
                    next(State.WAITING_FOR_QUEUE);
                }
                break;
            case WAITING_FOR_QUEUE:
                long ready = SeedQueue.getEntries().stream().filter(SeedQueueEntry::isReady).count();
                if (ready >= Math.min(2, SeedQueue.config.maxCapacity)) {
                    log("Queue: " + describeQueue() + ", hotkey state: " + Atum.hotkeyState);
                    if (Atum.hotkeyState != Atum.HotkeyState.INSIDE_WORLD) {
                        fail("Atum hotkey state is " + Atum.hotkeyState + " while in a world, the reset key would not work!");
                    }
                    resetStart = now;
                    Atum.hotkeyPressed = true;
                    next(State.RESETTING);
                }
                break;
            case RESETTING:
                if (client.world != null && client.field_3805 != null && client.getServer() != null && client.getServer().isLoading() && Atum.hotkeyState == Atum.HotkeyState.INSIDE_WORLD) {
                    resets++;
                    log("Reset #" + resets + " joined \"" + client.getServer().getLevelName() + "\" after " + (now - resetStart) + "ms. Queue: " + describeQueue());
                    checkServer(client);
                    if (resets >= RESETS) {
                        next(State.STOPPING);
                    } else {
                        next(State.WAITING_FOR_QUEUE);
                    }
                }
                break;
            case STOPPING:
                log("Stopping Atum, SeedQueue should clear the queue.");
                // SeedQueue.tick() notices this right after this method returns, the result is checked next tick
                Atum.isRunning = false;
                next(State.CHECK_STOPPED);
                break;
            case CHECK_STOPPED:
                if (SeedQueue.isActive() || !SeedQueue.getEntries().isEmpty()) {
                    fail("SeedQueue did not stop!");
                }
                finish(client);
                break;
            default:
                break;
        }
    }

    /**
     * The client can block outside of its tick loop (for example waiting on a server that crashed),
     * so the overall time limit is enforced from a separate thread.
     */
    private static void startWatchdog() {
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(Long.getLong("seedqueue.autotest.hardTimeout", 300_000L));
            } catch (InterruptedException e) {
                return;
            }
            if (state != State.DONE && !SeedQueueDeterminismTest.isDone() && !SeedQueueWallTest.isDone() && !SeedQueueSurfaceRaceTest.isDone() && !SeedQueueSoakTest.isDone()) {
                SeedQueue.LOGGER.error("SeedQueue-AutoTest | FAIL: Hard timeout in state {}, halting.", state);
                for (java.util.Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                    StringBuilder builder = new StringBuilder("SeedQueue-AutoTest | Thread ").append(entry.getKey().getName()).append(" (").append(entry.getKey().getState()).append(')');
                    for (StackTraceElement element : entry.getValue()) {
                        builder.append("\n\tat ").append(element);
                    }
                    SeedQueue.LOGGER.error(builder.toString());
                }
                Runtime.getRuntime().halt(2);
            }
        }, "SeedQueue AutoTest Watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void checkServer(MinecraftClient client) {
        MinecraftServer global = MinecraftServer.getServer();
        if (global != client.getServer()) {
            fail("MinecraftServer.getServer() is \"" + (global == null ? null : global.getLevelName()) + "\", expected the played server \"" + client.getServer().getLevelName() + "\"!");
        }
    }

    private static String describeQueue() {
        StringBuilder builder = new StringBuilder("[");
        for (SeedQueueEntry entry : SeedQueue.getEntries()) {
            if (builder.length() > 1) {
                builder.append(", ");
            }
            builder.append(entry.getWorldName()).append(' ').append(entry.getProgressPercentage()).append('%');
            if (entry.isPaused()) {
                builder.append(" (paused)");
            }
        }
        return builder.append(']').toString();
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
        SeedQueue.LOGGER.error("SeedQueue-AutoTest | FAIL: {}", message);
    }

    private static void log(String message) {
        SeedQueue.LOGGER.info("SeedQueue-AutoTest | {}", message);
    }

    private enum State {
        WAITING_FOR_TITLE,
        FIRST_WORLD,
        WAITING_FOR_QUEUE,
        RESETTING,
        STOPPING,
        CHECK_STOPPED,
        DONE
    }
}
