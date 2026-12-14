package me.contaria.seedqueue.debug;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.gui.wall.Layout;
import me.contaria.seedqueue.gui.wall.SeedQueuePreview;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.keybindings.SeedQueueKeyBindings;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.server.MinecraftServer;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.MixinEnvironment;

/**
 * Development-only Wall Screen test, enabled with {@code -Dseedqueue.autotest.mode=wall}.
 * <p>
 * Drives the Wall through the same entry points as real input ({@link SeedQueueWallScreen#onKey} and
 * {@link SeedQueueWallScreen#onMouse} with positions in framebuffer pixels): opens the Wall through Atum's reset,
 * locks, resets, resets all, plays a locked instance, resets back to the Wall, runs a benchmark and quits the Wall.
 * Screenshots of the Wall are saved to run-autotest/screenshots.
 */
public final class SeedQueueWallTest {
    public static final boolean ENABLED = SeedQueueAutoTest.ENABLED && "wall".equals(System.getProperty("seedqueue.autotest.mode"));
    private static final long STATE_TIMEOUT_MS = 120_000;
    private static final int BENCHMARK_RESETS = 30;

    private static State state = State.WAITING_FOR_TITLE;
    private static long stateStart;
    private static boolean failed;
    private static int screenshots;
    private static long filledSince;

    private static SeedQueueEntry lockedEntry;
    private static SeedQueueEntry resetEntry;

    private SeedQueueWallTest() {
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (stateStart == 0) {
            stateStart = now;
        }
        if (state != State.DONE && now - stateStart > STATE_TIMEOUT_MS) {
            fail("Timed out in state " + state + ", screen: " + client.currentScreen + ", queue: " + SeedQueue.getEntries().size());
            finish(client);
            return;
        }
        SeedQueueWallScreen wall = client.currentScreen instanceof SeedQueueWallScreen ? (SeedQueueWallScreen) client.currentScreen : null;

        switch (state) {
            case WAITING_FOR_TITLE:
                if (client.currentScreen instanceof TitleScreen) {
                    log("Auditing mixins...");
                    MixinEnvironment.getCurrentEnvironment().audit();
                    SeedQueue.config.maxCapacity = 8;
                    SeedQueue.config.maxConcurrently = 2;
                    SeedQueue.config.maxConcurrently_onWall = 4;
                    SeedQueue.config.useWall = true;
                    SeedQueue.config.rows = 2;
                    SeedQueue.config.columns = 2;
                    SeedQueue.config.bypassWall = false;
                    SeedQueue.config.benchmarkResets = BENCHMARK_RESETS;
                    SeedQueue.config.save();
                    client.options.pauseOnLostFocus = false;
                    Atum.isRunning = true;
                    Atum.loopPrevent2 = true;
                    next(State.FIRST_WORLD);
                    client.setScreen(new TitleScreen());
                }
                break;
            case FIRST_WORLD:
                if (inWorld(client)) {
                    log("Joined first world, SeedQueue active: " + SeedQueue.isActive() + ". Resetting to the Wall.");
                    Atum.hotkeyPressed = true;
                    next(State.WAIT_FOR_WALL);
                }
                break;
            case WAIT_FOR_WALL:
                if (wall != null) {
                    log("Wall opened (" + wall.getLayout().main.size() + " instances, " + client.width + "x" + client.height + ").");
                    next(State.WAIT_FOR_FILLED_WALL);
                }
                break;
            case WAIT_FOR_FILLED_WALL:
                if (wall != null && mainFilled(wall, true)) {
                    screenshot(client, "wall-filled");
                    log("All main instances ready: " + describe(wall));
                    next(State.LOCK_AND_RESET);
                }
                break;
            case LOCK_AND_RESET:
                if (wall == null || now - stateStart < 500) {
                    // wait for the reset cooldown
                    break;
                }
                lockedEntry = wall.getMainPreview(0).getSeedQueueEntry();
                press(wall, Keyboard.KEY_L, 0);
                check(lockedEntry.isLocked(), "lock key (L) on instance 0 did not lock it");

                resetEntry = wall.getMainPreview(1).getSeedQueueEntry();
                press(wall, Keyboard.KEY_E, 1);
                check(resetEntry.isDiscarded(), "reset key (E) on instance 1 did not discard it");
                check(!SeedQueue.getEntries().contains(resetEntry), "reset instance is still in the queue");
                log("Locked instance 0 and reset instance 1: " + describe(wall));
                next(State.WAIT_AFTER_RESET);
                break;
            case WAIT_AFTER_RESET:
                if (wall == null || !mainFilled(wall, false)) {
                    filledSince = 0;
                } else if (filledSince == 0) {
                    filledSince = now;
                } else if (now - filledSince > 500) {
                    // every instance has been visible for longer than the reset cooldown
                    check(wall.getMainPreview(1).getSeedQueueEntry() != resetEntry, "instance 1 was not replaced");
                    SeedQueueEntry[] before = new SeedQueueEntry[4];
                    for (int i = 0; i < 4; i++) {
                        before[i] = wall.getMainPreview(i).getSeedQueueEntry();
                    }
                    press(wall, Keyboard.KEY_T, 3);
                    check(!lockedEntry.isDiscarded(), "reset all (T) discarded the locked instance");
                    for (int i = 1; i < 4; i++) {
                        check(before[i].isDiscarded(), "reset all (T) did not discard instance " + i);
                    }
                    log("Reset all: locked instance kept, others discarded.");
                    next(State.WAIT_AFTER_RESET_ALL);
                }
                break;
            case WAIT_AFTER_RESET_ALL:
                if (wall != null && mainFilled(wall, false)) {
                    screenshot(client, "wall-locked");
                    check(wall.getMainPreview(0) != null && wall.getMainPreview(0).getSeedQueueEntry() == lockedEntry, "locked instance moved away from position 0");
                    log("Playing the locked instance with a mouse click bound to play.");
                    // bind play to the left mouse button for this, to also test mouse input
                    int playCode = SeedQueueKeyBindings.play.getCode();
                    SeedQueueKeyBindings.play.setCode(-100);
                    click(wall, 0, 0);
                    SeedQueueKeyBindings.play.setCode(playCode);
                    check(client.getServer() == lockedEntry.getServer(), "the played server is not the locked instance's server");
                    next(State.PLAYING);
                }
                break;
            case PLAYING:
                if (inWorld(client) && Atum.hotkeyState == Atum.HotkeyState.INSIDE_WORLD) {
                    check(MinecraftServer.getServer() == client.getServer(), "MinecraftServer.getServer() is not the played server");
                    log("Joined \"" + client.getServer().getLevelName() + "\" from the Wall. Resetting back to the Wall.");
                    Atum.hotkeyPressed = true;
                    next(State.BACK_TO_WALL);
                }
                break;
            case BACK_TO_WALL:
                if (wall != null && mainFilled(wall, false)) {
                    log("Back on the Wall. Starting a benchmark of " + BENCHMARK_RESETS + " resets.");
                    int code = SeedQueueKeyBindings.startBenchmark.getCode();
                    SeedQueueKeyBindings.startBenchmark.setCode(Keyboard.KEY_B);
                    press(wall, Keyboard.KEY_B, 0);
                    SeedQueueKeyBindings.startBenchmark.setCode(code);
                    check(wall.isBenchmarking(), "start benchmark did not start a benchmark");
                    next(State.BENCHMARK);
                }
                break;
            case BENCHMARK:
                if (wall != null && !wall.isBenchmarking()) {
                    log("Benchmark finished: " + wall.getBenchmarkedSeeds() + " resets in " + (now - stateStart) + "ms.");
                    check(wall.getBenchmarkedSeeds() >= BENCHMARK_RESETS, "benchmark finished early");
                    next(State.AFTER_BENCHMARK);
                }
                break;
            case AFTER_BENCHMARK:
                if (wall != null && now - stateStart > 1000) {
                    screenshot(client, "wall-benchmark");
                    press(wall, Keyboard.KEY_ESCAPE, 0);
                    check(client.currentScreen instanceof TitleScreen, "quit wall (Escape) did not open the title screen");
                    next(State.CHECK_STOPPED);
                }
                break;
            case CHECK_STOPPED:
                if (now - stateStart > 500) {
                    check(!SeedQueue.isActive() && SeedQueue.getEntries().isEmpty(), "SeedQueue did not stop after quitting the wall");
                    check(!Atum.isRunning, "Atum is still running after quitting the wall");
                    finish(client);
                }
                break;
            default:
                break;
        }
    }

    private static boolean inWorld(MinecraftClient client) {
        return client.world != null && client.field_3805 != null && client.getServer() != null && client.getServer().isLoading() && client.currentScreen == null;
    }

    private static boolean mainFilled(SeedQueueWallScreen wall, boolean ready) {
        for (int i = 0; i < wall.getLayout().main.size(); i++) {
            SeedQueuePreview preview = wall.getMainPreview(i);
            if (preview == null || !preview.areInteractionsAllowed() || (ready && !preview.getSeedQueueEntry().isReady())) {
                return false;
            }
        }
        return true;
    }

    private static void press(SeedQueueWallScreen wall, int keyCode, int instance) {
        Layout.Pos pos = wall.getLayout().main.getPos(instance);
        wall.onKey(keyCode, pos.x + pos.width / 2.0, pos.y + pos.height / 2.0);
    }

    private static void click(SeedQueueWallScreen wall, int button, int instance) {
        Layout.Pos pos = wall.getLayout().main.getPos(instance);
        wall.onMouse(button, pos.x + pos.width / 2.0, pos.y + pos.height / 2.0);
    }

    private static String describe(SeedQueueWallScreen wall) {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < wall.getLayout().main.size(); i++) {
            SeedQueuePreview preview = wall.getMainPreview(i);
            if (i > 0) {
                builder.append(", ");
            }
            if (preview == null) {
                builder.append("empty");
            } else {
                SeedQueueEntry entry = preview.getSeedQueueEntry();
                builder.append(entry.getWorldName()).append(' ').append(entry.getProgressPercentage()).append('%').append(entry.isLocked() ? " locked" : "");
            }
        }
        return builder.append("], queue: ").append(SeedQueue.getEntries().size()).toString();
    }

    private static void screenshot(MinecraftClient client, String name) {
        ScreenshotUtils.saveScreenshot(client.runDirectory, name + "-" + (++screenshots) + ".png", client.width, client.height, client.getFramebuffer());
        log("Saved screenshot " + name + "-" + screenshots + ".png");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            fail(message);
        }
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
        SeedQueue.LOGGER.error("SeedQueue-WallTest | FAIL: {}", message);
    }

    private static void log(String message) {
        SeedQueue.LOGGER.info("SeedQueue-WallTest | {}", message);
    }

    public static boolean isDone() {
        return state == State.DONE;
    }

    private enum State {
        WAITING_FOR_TITLE,
        FIRST_WORLD,
        WAIT_FOR_WALL,
        WAIT_FOR_FILLED_WALL,
        LOCK_AND_RESET,
        WAIT_AFTER_RESET,
        WAIT_AFTER_RESET_ALL,
        PLAYING,
        BACK_TO_WALL,
        BENCHMARK,
        AFTER_BENCHMARK,
        CHECK_STOPPED,
        DONE
    }
}
