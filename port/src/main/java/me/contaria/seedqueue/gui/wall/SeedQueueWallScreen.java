package me.contaria.seedqueue.gui.wall;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.SeedQueueThread;
import me.contaria.seedqueue.keybindings.SeedQueueKeyBindings;
import me.contaria.seedqueue.mixin.accessor.WorldRendererAccessor;
import me.contaria.seedqueue.worldpreview.WorldPreviewProperties;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import org.lwjgl.opengl.Display;
import me.contaria.seedqueue.sounds.SeedQueueSounds;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import me.contaria.seedqueue.keybindings.SeedQueueMultiKeyBinding;
import org.lwjgl.input.Keyboard;
import net.minecraft.client.util.Window;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.*;
import java.util.function.Predicate;

/**
 * The Wall Screen, ported from 1.16 SeedQueue.
 * <p>
 * The instance management (main, locked and preparing groups, locking, resetting, scheduling, benchmarking) follows
 * 1.16 closely. Previews are rendered like 1.8.9 SeedQueue (see {@link SeedQueuePreview}), each instance is drawn
 * into its own viewport. Positions are in framebuffer pixels like 1.16, so custom layouts work the same.
 */
public class SeedQueueWallScreen extends Screen {
    private static final Set<WorldRenderer> WORLD_RENDERERS = new HashSet<>();

    public static final Identifier CUSTOM_LAYOUT = new Identifier("seedqueue", "wall/custom_layout.json");
    private static final Identifier WALL_BACKGROUND = new Identifier("seedqueue", "textures/gui/wall/background.png");
    private static final Identifier WALL_OVERLAY = new Identifier("seedqueue", "textures/gui/wall/overlay.png");
    private static final Identifier INSTANCE_BACKGROUND = new Identifier("seedqueue", "textures/gui/wall/instance_background.png");
    private static final Identifier INSTANCE_OVERLAY = new Identifier("seedqueue", "textures/gui/wall/instance_overlay.png");
    private static final Identifier LOCK = new Identifier("seedqueue", "textures/gui/wall/lock.png");

    protected Layout layout;
    private SeedQueuePreview[] mainPreviews = new SeedQueuePreview[0];
    @Nullable
    private List<SeedQueuePreview> lockedPreviews;
    private List<SeedQueuePreview> preparingPreviews = new ArrayList<>();

    private final Set<Integer> blockedMainPositions = new HashSet<>();

    private final Set<SeedQueueEntry> scheduledEntries = new LinkedHashSet<>();
    private boolean playedScheduledEnterWarning;

    @Nullable
    private SeedQueuePreview lastLockedPreview;

    @Nullable
    private Identifier background;
    @Nullable
    private Identifier overlay;
    @Nullable
    private Identifier instanceBackground;
    @Nullable
    private Identifier instanceOverlay;
    private int lockWidth = 16;
    private int lockHeight = 26;

    private int ticks;
    protected int frame;
    private long frameStart;
    @Nullable
    private Layout.Pos currentPos;
    private int nextResetSoundTick;

    protected long benchmarkStart;
    protected int benchmarkedSeeds;
    protected int benchmarkGoal;
    protected long benchmarkFinish;
    protected boolean showFinishedBenchmarkResults;

    @Override
    public void init() {
        this.layout = Layout.createLayout();
        this.mainPreviews = new SeedQueuePreview[this.layout.main.size()];
        this.lockedPreviews = this.layout.locked != null ? new ArrayList<>() : null;
        this.preparingPreviews = new ArrayList<>();
        this.blockedMainPositions.clear();
        this.background = this.findTexture(WALL_BACKGROUND);
        this.overlay = this.findTexture(WALL_OVERLAY);
        this.instanceBackground = this.findTexture(INSTANCE_BACKGROUND);
        this.instanceOverlay = this.findTexture(INSTANCE_OVERLAY);
        this.loadLockSize();
    }

    @Nullable
    private Identifier findTexture(Identifier id) {
        try (InputStream ignored = this.client.getResourceManager().getResource(id).getInputStream()) {
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    private void loadLockSize() {
        try (InputStream stream = this.client.getResourceManager().getResource(LOCK).getInputStream()) {
            BufferedImage image = ImageIO.read(stream);
            this.lockWidth = image.getWidth();
            this.lockHeight = image.getHeight();
        } catch (Exception e) {
            SeedQueue.LOGGER.warn("Failed to read the lock texture size!", e);
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float tickDelta) {
        this.frame++;
        this.frameStart = System.nanoTime();

        this.updatePreviews();

        if (this.background != null) {
            this.drawFullscreenTexture(this.background, this.width, this.height);
        } else {
            this.renderDirtBackground(0);
        }

        for (int i = 0; i < this.layout.main.size(); i++) {
            this.renderInstance(this.mainPreviews[i], this.layout.main, i);
        }
        if (this.layout.locked != null && this.lockedPreviews != null) {
            for (int i = 0; i < this.layout.locked.size(); i++) {
                this.renderInstance(i < this.lockedPreviews.size() ? this.lockedPreviews.get(i) : null, this.layout.locked, i);
            }
        }
        int i = 0;
        for (Layout.Group group : this.layout.preparing) {
            int offset = i;
            for (; i < offset + group.size(); i++) {
                this.renderInstance(i < this.preparingPreviews.size() ? this.preparingPreviews.get(i) : null, group, i - offset);
            }
        }

        for (; i < this.preparingPreviews.size(); i++) {
            this.preparingPreviews.get(i).build();
        }

        this.resetViewport();

        if (this.overlay != null) {
            this.drawFullscreenTexture(this.overlay, this.width, this.height);
        }
        this.renderBenchmark();
    }

    private void renderInstance(@Nullable SeedQueuePreview instance, Layout.Group group, int index) {
        Layout.Pos pos = group.getPos(index);
        if (pos == null) {
            return;
        }

        this.setViewport(pos);

        if (instance == null || (SeedQueue.config.waitForPreviewSetup && !instance.isRenderingReady())) {
            this.renderInstanceBackground(group, index);
            if (instance != null) {
                instance.build();
            }
            this.resetViewport();
            return;
        }

        SeedQueueWallScreen.startRenderingPreview();
        instance.render();
        SeedQueueWallScreen.stopRenderingPreview();

        this.renderInstanceOverlay(group);

        this.resetViewport();

        if (instance.getSeedQueueEntry().isLocked()) {
            this.drawLock(pos);
        }
    }

    private void renderInstanceBackground(Layout.Group group, int index) {
        if (!group.instanceBackground) {
            return;
        }
        if (!SeedQueue.config.waitForPreviewSetup && this.layout.main == group && !this.blockedMainPositions.contains(index)) {
            this.renderPreviewBackground();
            this.renderInstanceOverlay(group);
        } else if (this.instanceBackground != null) {
            this.drawFullscreenTexture(this.instanceBackground, this.width, this.height);
        }
    }

    private void renderPreviewBackground() {
        int scale = SeedQueue.config.calculateSimulatedScaleFactor(
                this.client.options.guiScale,
                this.client.options.forcesUnicodeFont
        );
        int width = SeedQueue.config.simulatedWindowSize.width() / scale;
        int height = SeedQueue.config.simulatedWindowSize.height() / scale;

        this.setOrtho(width, height);
        SeedQueuePreview.renderBackground(width, height);
        this.resetOrtho();
    }

    private void renderInstanceOverlay(Layout.Group group) {
        if (group.instanceOverlay && this.instanceOverlay != null) {
            this.drawFullscreenTexture(this.instanceOverlay, this.width, this.height);
        }
    }

    private void drawLock(Layout.Pos pos) {
        this.setOrtho(this.client.width, this.client.height);
        // like 1.16, the lock is drawn at the left of the instance with the full height of the instance
        int fullWidth = (int) ((double) pos.height * this.lockWidth / this.lockHeight);
        int width = Math.min(pos.width, fullWidth);
        this.client.getTextureManager().bindTexture(LOCK);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        DrawableHelper.drawTexture(pos.x, pos.y, 0.0F, 0.0F, (int) ((double) this.lockWidth * width / fullWidth), this.lockHeight, width, pos.height, this.lockWidth, this.lockHeight);
        GL11.glDisable(GL11.GL_BLEND);
        this.resetOrtho();
    }

    private void drawTexture(Identifier texture, int x, int y, int width, int height) {
        this.client.getTextureManager().bindTexture(texture);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        DrawableHelper.drawTexture(x, y, 0.0F, 0.0F, width, height, width, height);
        GL11.glDisable(GL11.GL_BLEND);
    }

    private void drawFullscreenTexture(Identifier texture, int width, int height) {
        this.drawTexture(texture, 0, 0, width, height);
    }

    private void renderBenchmark() {
        String text = null;
        if (this.isBenchmarking()) {
            text = String.format("Benchmark: %d/%d resets, %.2fs", this.benchmarkedSeeds, this.benchmarkGoal, (System.currentTimeMillis() - this.benchmarkStart) / 1000.0);
        } else if (this.showFinishedBenchmarkResults) {
            double seconds = (this.benchmarkFinish - this.benchmarkStart) / 1000.0;
            text = String.format("Benchmark finished: %d resets in %.2fs (%.2f/s)", this.benchmarkedSeeds, seconds, seconds > 0 ? this.benchmarkedSeeds / seconds : 0.0);
        }
        if (text != null) {
            DrawableHelper.fill(2, 2, 6 + this.textRenderer.getStringWidth(text), 6 + this.textRenderer.fontHeight, 0x90000000);
            this.textRenderer.draw(text, 4, 4, 0xFFFFFF, true);
        }
    }

    private void setViewport(Layout.Pos pos) {
        this.setViewport(pos.x, this.client.height - pos.height - pos.y, pos.width, pos.height);
        this.currentPos = pos;
    }

    private void setViewport(int x, int y, int width, int height) {
        GL11.glViewport(x, y, width, height);
    }

    protected void refreshViewport() {
        if (this.currentPos != null) {
            SeedQueueWallScreen.stopRenderingPreview();
            this.setViewport(this.currentPos);
            SeedQueueWallScreen.startRenderingPreview();
        }
    }

    private void resetViewport() {
        Window window = new Window(this.client, this.client.width, this.client.height);
        this.setViewport(0, 0, this.client.width, this.client.height);
        this.setOrtho(window.getWidth(), window.getHeight());
        this.currentPos = null;
    }

    protected void setOrtho(double width, double height) {
        // see GameRenderer#setupHudMatrixMode or WorldPreviewProperties#renderWorld
        // we need this to reset the ortho projection after simulating a different window size
        GL11.glClear(256);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, width, height, 0.0D, 1000.0D, 3000.0D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, -2000.0F);
    }

    protected void resetOrtho() {
        this.setOrtho(this.width, this.height);
    }

    /**
     * 1.7.10 addition: chunks of previews are built on the render thread (1.8.9 has chunk builder threads),
     * like GameRenderer#renderWorld in game they are built until half the frame time (at the Wall FPS) has passed.
     * Each preview still builds at least one chunk per frame.
     */
    protected long getBuildDeadline() {
        return this.frameStart + 1000000000L / SeedQueue.config.wallFPS / 2;
    }

    private boolean playSound(Identifier sound) {
        // spread out reset sounds over multiple ticks
        if (sound == SeedQueueSounds.RESET_INSTANCE) {
            if (this.nextResetSoundTick >= this.ticks) {
                return SeedQueueSounds.play(sound, ++this.nextResetSoundTick - this.ticks);
            }
            this.nextResetSoundTick = this.ticks;
        }
        return SeedQueueSounds.play(sound);
    }

    private void updatePreviews() {
        this.updateLockedPreviews();
        this.updatePreparingPreviews();
        this.updateMainPreviews();
    }

    private void addLockedPreview(SeedQueuePreview preview) {
        Objects.requireNonNull(this.lockedPreviews).add(preview);
        preview.getSeedQueueEntry().mainPosition = -1;
    }

    private void updateLockedPreviews() {
        if (this.lockedPreviews == null) {
            return;
        }
        for (SeedQueueEntry entry : this.getAvailableSeedQueueEntries()) {
            if (entry.isLocked()) {
                this.addLockedPreview(new SeedQueuePreview(this, entry));
            }
        }
        for (int i = 0; i < this.mainPreviews.length; i++) {
            SeedQueuePreview instance = this.mainPreviews[i];
            if (instance != null && instance.getSeedQueueEntry().isLocked()) {
                this.addLockedPreview(instance);
                this.mainPreviews[i] = null;
                if (!this.layout.replaceLockedInstances) {
                    this.blockedMainPositions.add(i);
                }
            }
        }
        for (SeedQueuePreview instance : this.preparingPreviews) {
            if (instance.getSeedQueueEntry().isLocked()) {
                this.addLockedPreview(instance);
            }
        }
        this.preparingPreviews.removeAll(this.lockedPreviews);
    }

    private void updateMainPreviews() {
        // previews that have been in the main group before go back to their old position
        int preparingCount = this.preparingPreviews.size();
        for (int i = 0; i < preparingCount; i++) {
            SeedQueuePreview preview = this.preparingPreviews.get(0);
            int position = preview.getSeedQueueEntry().mainPosition;
            if (position == -1) {
                break;
            }
            if (position >= this.mainPreviews.length) {
                preview.getSeedQueueEntry().mainPosition = -1;
                continue;
            }
            if (this.mainPreviews[position] != null) {
                SeedQueue.LOGGER.warn("Main preview {} already populated", position);
                break;
            }
            this.mainPreviews[position] = preview;
            this.preparingPreviews.remove(0);
        }

        this.preparingPreviews.sort(Comparator.comparing(SeedQueuePreview::isRenderingReady, Comparator.reverseOrder()));

        List<Integer> previewsOrder = new ArrayList<>();
        for (int i = 0; i < this.mainPreviews.length; i++) {
            previewsOrder.add(i);
        }
        if (this.layout.mainFillOrder == Layout.MainFillOrder.RANDOM) {
            Collections.shuffle(previewsOrder);
        } else if (this.layout.mainFillOrder == Layout.MainFillOrder.BACKWARD) {
            Collections.reverse(previewsOrder);
        }

        for (int i : previewsOrder) {
            if (this.preparingPreviews.isEmpty() || SeedQueue.config.waitForPreviewSetup && !this.preparingPreviews.get(0).isRenderingReady()) {
                break;
            }
            if (this.mainPreviews[i] == null && !this.blockedMainPositions.contains(i)) {
                this.mainPreviews[i] = this.preparingPreviews.remove(0);
                this.mainPreviews[i].resetCooldown();
                if (this.mainPreviews[i].getSeedQueueEntry().mainPosition != -1) {
                    SeedQueue.LOGGER.warn("Main preview {} already assigned a position", i);
                } else {
                    this.mainPreviews[i].getSeedQueueEntry().mainPosition = i;
                }
            }
        }
    }

    private void updatePreparingPreviews() {
        int emptyMain = 0;
        for (SeedQueuePreview preview : this.mainPreviews) {
            if (preview == null) {
                emptyMain++;
            }
        }
        int urgent = emptyMain - Math.min(this.blockedMainPositions.size(), this.preparingPreviews.size());
        int capacity = this.getBackgroundPreviews() + urgent;
        if (this.preparingPreviews.size() < capacity) {
            int budget = Math.max(1, urgent);

            // previews which have been in the main group before have a position assigned,
            // they are sorted first so they can be restored to their position before other previews take it
            List<SeedQueueEntry> entries = this.getAvailableSeedQueueEntries();
            entries.sort(Comparator.comparing((SeedQueueEntry entry) -> entry.mainPosition).reversed());

            for (SeedQueueEntry entry : entries) {
                this.preparingPreviews.add(new SeedQueuePreview(this, entry));
                if (--budget <= 0) {
                    break;
                }
            }
        } else {
            clearWorldRenderer(getClearableWorldRenderer());
        }
    }

    private int getBackgroundPreviews() {
        if (SeedQueue.config.preparingPreviews == -1) {
            int mainGroupSize = this.layout.main.size();
            int preparingGroupSize = Layout.Group.totalSize(this.layout.preparing);
            return Math.max(0, Math.min(Math.max(mainGroupSize, preparingGroupSize), SeedQueue.config.maxCapacity - mainGroupSize));
        }
        return SeedQueue.config.preparingPreviews;
    }

    private List<SeedQueueEntry> getAvailableSeedQueueEntries() {
        List<SeedQueueEntry> entries = SeedQueue.getEntries();
        for (SeedQueuePreview instance : this.getInstances()) {
            entries.remove(instance.getSeedQueueEntry());
        }
        if (SeedQueue.config.waitForPreviewSetup) {
            entries.removeIf(entry -> !entry.hasWorldPreview());
        }
        return entries;
    }

    @Override
    protected void keyPressed(char chr, int keyCode) {
        // mouse position in framebuffer pixels, origin at the top left
        this.onKey(keyCode, Mouse.getX(), this.client.height - Mouse.getY() - 1);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        this.onMouse(button, Mouse.getEventX(), this.client.height - Mouse.getEventY() - 1);
    }

    /**
     * Handles a key press with the mouse at the given position in framebuffer pixels.
     */
    public void onKey(int keyCode, double mouseX, double mouseY) {
        // like 1.8.9 SeedQueue, Shift+Escape quits the Wall
        if (keyCode == Keyboard.KEY_ESCAPE && Screen.hasShiftDown() && !this.isBenchmarking()) {
            this.quit();
            return;
        }
        this.handleInput(keyBinding -> keyBinding.matchesKey(keyCode), mouseX, mouseY);
    }

    /**
     * Stops resetting and leaves the Wall Screen.
     */
    public void quit() {
        // 1.7.10 Atum has no stop method (1.8.9 SeedQueue calls Atum#stopRunning),
        // SeedQueue stops itself once Atum stops running (see SeedQueue.tick)
        Atum.isRunning = false;
        this.client.setScreen(new TitleScreen());
    }

    /**
     * Handles a mouse click at the given position in framebuffer pixels.
     */
    public void onMouse(int button, double mouseX, double mouseY) {
        this.handleInput(keyBinding -> keyBinding.matchesMouse(button), mouseX, mouseY);
    }

    private void handleInput(Predicate<SeedQueueMultiKeyBinding> matches, double mouseX, double mouseY) {
        if (this.isBenchmarking()) {
            if (matches.test(SeedQueueKeyBindings.cancelBenchmark)) {
                this.stopBenchmark();
            }
            return;
        }

        if (matches.test(SeedQueueKeyBindings.startBenchmark)) {
            this.startBenchmark();
            return;
        }

        if (matches.test(SeedQueueKeyBindings.resetAll)) {
            this.resetAllInstances();
        }
        if (matches.test(SeedQueueKeyBindings.resetColumn)) {
            this.resetColumn(mouseX);
        }
        if (matches.test(SeedQueueKeyBindings.resetRow)) {
            this.resetRow(mouseY);
        }
        if (matches.test(SeedQueueKeyBindings.playNextLock)) {
            this.playNextLock();
        }
        if (matches.test(SeedQueueKeyBindings.scheduleAll)) {
            this.scheduleAll();
        }

        SeedQueuePreview instance = this.getInstance(mouseX, mouseY);
        if (instance == null) {
            return;
        }

        if (matches.test(SeedQueueKeyBindings.play)) {
            this.playInstance(instance);
        }
        if (matches.test(SeedQueueKeyBindings.lock)) {
            this.lockInstance(instance);
        }
        if (matches.test(SeedQueueKeyBindings.reset)) {
            this.resetInstance(instance, true, false, true);
        }
        if (matches.test(SeedQueueKeyBindings.focusReset)) {
            this.focusReset(instance);
        }
        if (matches.test(SeedQueueKeyBindings.scheduleJoin)) {
            this.scheduleJoin(instance);
        }
    }

    @Nullable
    private SeedQueuePreview getInstance(double x, double y) {
        // traverse the layout in reverse to catch the instance rendered on top
        for (int i = this.layout.preparing.length - 1; i >= 0; i--) {
            int index = this.getIndex(this.layout.preparing[i], x, y);
            int offset = 0;
            for (int j = 0; j < i; j++) {
                offset += this.layout.preparing[j].size();
            }
            if (index != -1 && offset + index < this.preparingPreviews.size()) {
                return this.preparingPreviews.get(offset + index);
            }
        }
        if (this.layout.locked != null && this.lockedPreviews != null) {
            int index = this.getIndex(this.layout.locked, x, y);
            if (index != -1 && index < this.lockedPreviews.size()) {
                return this.lockedPreviews.get(index);
            }
        }
        int index = this.getIndex(this.layout.main, x, y);
        return index != -1 ? this.mainPreviews[index] : null;
    }

    private int getIndex(Layout.Group group, double x, double y) {
        if (group.cosmetic) {
            return -1;
        }
        for (int i = group.size() - 1; i >= 0; i--) {
            Layout.Pos pos = group.getPos(i);
            if (pos != null && pos.contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private List<SeedQueuePreview> getInstances() {
        List<SeedQueuePreview> instances = new ArrayList<>();
        for (SeedQueuePreview instance : this.mainPreviews) {
            if (instance != null) {
                instances.add(instance);
            }
        }
        instances.addAll(this.preparingPreviews);
        if (this.lockedPreviews != null) {
            instances.addAll(this.lockedPreviews);
        }
        return instances;
    }

    private void playInstance(SeedQueuePreview instance) {
        if (instance.areInteractionsAllowed() && this.canPlayInstance(instance.getSeedQueueEntry())) {
            if (this.removePreview(instance)) {
                this.playEntry(instance.getSeedQueueEntry());
                return;
            }
        } else {
            this.lockInstance(instance);
        }

        if (SeedQueue.config.smartSwitch) {
            this.playNextLock();
        }
    }

    private void playInstance(SeedQueueEntry entry) {
        if (this.canPlayInstance(entry)) {
            this.removePreview(this.getPreview(entry));
            this.playEntry(entry);
        }
    }

    private void playEntry(SeedQueueEntry entry) {
        this.playSound(SeedQueueSounds.PLAY_INSTANCE);
        this.scheduledEntries.remove(entry);
        SeedQueue.playEntry(entry);
    }

    private boolean canPlayInstance(SeedQueueEntry entry) {
        return this.client.currentScreen == this && !this.client.isIntegratedServerRunning() && entry.isReady();
    }

    private void lockInstance(SeedQueuePreview instance) {
        if (instance.areInteractionsAllowed() && instance.getSeedQueueEntry().lock()) {
            if (this.lockedPreviews != null) {
                int index;
                if (!this.layout.replaceLockedInstances && (index = Arrays.asList(this.mainPreviews).indexOf(instance)) != -1) {
                    this.blockedMainPositions.add(index);
                }
                if (this.removePreview(instance)) {
                    this.addLockedPreview(instance);
                }
            }
            this.lastLockedPreview = instance;
            this.playSound(SeedQueueSounds.LOCK_INSTANCE);
        }
    }

    private boolean resetInstance(@Nullable SeedQueuePreview instance, boolean ignoreLock, boolean ignoreResetCooldown, boolean playSound) {
        if (instance == null || !instance.canReset(ignoreLock, ignoreResetCooldown) || !this.removePreview(instance)) {
            return false;
        }

        SeedQueue.discard(instance.getSeedQueueEntry());

        this.scheduledEntries.remove(instance.getSeedQueueEntry());
        if (this.lastLockedPreview == instance) {
            this.lastLockedPreview = null;
        }

        if (playSound) {
            this.playSound(SeedQueueSounds.RESET_INSTANCE);
        }
        this.showFinishedBenchmarkResults = false;
        return true;
    }

    @Nullable
    private SeedQueuePreview getPreview(SeedQueueEntry entry) {
        for (SeedQueuePreview preview : this.getInstances()) {
            if (entry == preview.getSeedQueueEntry()) {
                return preview;
            }
        }
        return null;
    }

    private boolean removePreview(@Nullable SeedQueuePreview preview) {
        if (preview == null) {
            return false;
        }
        boolean removed = false;
        for (int i = 0; i < this.mainPreviews.length; i++) {
            if (this.mainPreviews[i] == preview) {
                this.mainPreviews[i] = null;
                removed = true;
            }
        }
        removed |= this.preparingPreviews.remove(preview);
        if (this.lockedPreviews != null) {
            removed |= this.lockedPreviews.remove(preview);
        }
        return removed;
    }

    private void resetAllInstances() {
        boolean playSound = !this.playSound(SeedQueueSounds.RESET_ALL);
        for (SeedQueuePreview instance : this.mainPreviews) {
            this.resetInstance(instance, false, false, playSound);
        }
        this.blockedMainPositions.clear();
    }

    private void focusReset(SeedQueuePreview instance) {
        this.playInstance(instance);
        this.resetAllInstances();
    }

    private void resetColumn(double x) {
        boolean playSound = !this.playSound(SeedQueueSounds.RESET_COLUMN);
        for (int i = 0; i < this.mainPreviews.length; i++) {
            Layout.Pos pos = this.layout.main.getPos(i);
            if (pos != null && x >= pos.x && x <= pos.x + pos.width) {
                this.resetInstance(this.mainPreviews[i], false, false, playSound);
            }
        }
    }

    private void resetRow(double y) {
        boolean playSound = !this.playSound(SeedQueueSounds.RESET_ROW);
        for (int i = 0; i < this.mainPreviews.length; i++) {
            Layout.Pos pos = this.layout.main.getPos(i);
            if (pos != null && y >= pos.y && y <= pos.y + pos.height) {
                this.resetInstance(this.mainPreviews[i], false, false, playSound);
            }
        }
    }

    private void playNextLock() {
        SeedQueue.getEntryMatching(entry -> entry.isLocked() && entry.isReady()).ifPresent(this::playInstance);
    }

    private void scheduleAll() {
        this.playSound(SeedQueueSounds.SCHEDULE_ALL);
        for (SeedQueueEntry entry : SeedQueue.getEntries()) {
            if (!entry.isLocked()) {
                continue;
            }
            this.scheduleJoin(entry);
            if (entry.isLoaded()) {
                break;
            }
        }
    }

    private void scheduleJoin(SeedQueuePreview instance) {
        if (instance.areInteractionsAllowed()) {
            this.lockInstance(instance);
            if (this.scheduleJoin(instance.getSeedQueueEntry())) {
                this.playSound(SeedQueueSounds.SCHEDULE_JOIN);
            }
        }
    }

    private boolean scheduleJoin(SeedQueueEntry entry) {
        if (!entry.isLocked()) {
            SeedQueue.LOGGER.warn("Tried to schedule join but entry isn't locked!");
            return false;
        }
        if (this.canPlayInstance(entry)) {
            this.playInstance(entry);
            return false;
        }
        return this.scheduledEntries.add(entry);
    }

    /**
     * Called after every frame, joins the first scheduled entry that is ready.
     */
    public void joinScheduledInstance() {
        // catch the case where someone resets a scheduled entry after it has played the warning sound
        this.playedScheduledEnterWarning &= !this.scheduledEntries.isEmpty();

        for (SeedQueueEntry entry : this.scheduledEntries) {
            if (!this.playedScheduledEnterWarning && entry.getProgressPercentage() >= 95) {
                this.playSound(SeedQueueSounds.SCHEDULED_JOIN_WARNING);
                this.playedScheduledEnterWarning = true;
            }
            if (entry.isReady()) {
                this.playInstance(entry);
                break;
            }
        }
    }

    @Override
    public void tick() {
        this.ticks++;
        if (!SeedQueue.isActive()) {
            this.client.setScreen(new TitleScreen());
        }
    }

    /**
     * Called after every frame, starts the reset cooldown of instances that have been shown for the first time.
     */
    public void populateResetCooldowns() {
        long cooldownStart = System.currentTimeMillis();
        for (SeedQueuePreview instance : this.getInstances()) {
            instance.populateCooldownStart(cooldownStart);
        }
    }

    private void startBenchmark() {
        this.clearSeedQueueForBenchmark();
        this.benchmarkGoal = SeedQueue.config.benchmarkResets;
        this.benchmarkStart = System.currentTimeMillis();
        this.benchmarkedSeeds = 0;
        this.showFinishedBenchmarkResults = false;
        SeedQueue.LOGGER.info("BENCHMARK | Starting benchmark with a goal of {} resets.", this.benchmarkGoal);
        this.playSound(SeedQueueSounds.START_BENCHMARK);
    }

    private void stopBenchmark() {
        if (this.isBenchmarking()) {
            this.benchmarkGoal = this.benchmarkedSeeds;
            this.finishBenchmark();
        }
    }

    private void clearSeedQueueForBenchmark() {
        // clearing the queue is synchronized with world creation so no world created during the benchmark can be played
        synchronized (SeedQueueThread.WORLD_CREATION_LOCK) {
            for (SeedQueueEntry entry : SeedQueue.getEntries()) {
                SeedQueue.discard(entry);
            }
            for (SeedQueuePreview instance : this.getInstances()) {
                this.removePreview(instance);
            }
            this.scheduledEntries.clear();
            this.lastLockedPreview = null;
        }
    }

    private void finishBenchmark() {
        this.benchmarkFinish = System.currentTimeMillis();
        SeedQueue.LOGGER.info("BENCHMARK | Reset {} seeds in {} seconds.", this.benchmarkedSeeds, Math.round((this.benchmarkFinish - this.benchmarkStart) / 10.0) / 100.0);
        this.playSound(SeedQueueSounds.FINISH_BENCHMARK);
        this.showFinishedBenchmarkResults = true;

        // worlds created during the benchmark are cleared once it finishes
        this.clearSeedQueueForBenchmark();
    }

    /**
     * Called after every frame, resets every instance while benchmarking.
     */
    public void tickBenchmark() {
        if (!this.isBenchmarking()) {
            return;
        }
        for (SeedQueuePreview instance : this.getInstances()) {
            if (this.resetInstance(instance, true, true, false)) {
                this.benchmarkedSeeds++;
                if (!this.isBenchmarking()) {
                    this.finishBenchmark();
                    break;
                }
                if (this.benchmarkedSeeds % 100 == 0) {
                    SeedQueue.LOGGER.info("BENCHMARK | Reset {} seeds in {} seconds...", this.benchmarkedSeeds, Math.round((System.currentTimeMillis() - this.benchmarkStart) / 10.0) / 100.0);
                }
            }
        }
    }

    public boolean isBenchmarking() {
        return this.benchmarkedSeeds < this.benchmarkGoal;
    }

    public int getBenchmarkedSeeds() {
        return this.benchmarkedSeeds;
    }

    public Layout getLayout() {
        return this.layout;
    }

    /**
     * @return The main group instance at the given index, for tests.
     */
    @Nullable
    public SeedQueuePreview getMainPreview(int index) {
        return index >= 0 && index < this.mainPreviews.length ? this.mainPreviews[index] : null;
    }

    @Override
    public boolean shouldPauseGame() {
        return false;
    }

    public static WorldRenderer getOrCreateWorldRenderer(ClientWorld world) {
        WorldRenderer worldRenderer = getWorldRenderer(world);
        if (worldRenderer != null) {
            return worldRenderer;
        }
        worldRenderer = getClearableWorldRenderer();
        if (worldRenderer != null) {
            worldRenderer.setWorld(world);
            return worldRenderer;
        }
        worldRenderer = getClearedWorldRenderer();
        if (worldRenderer != null) {
            worldRenderer.setWorld(world);
            return worldRenderer;
        }
        worldRenderer = new WorldRenderer(MinecraftClient.getInstance());
        WORLD_RENDERERS.add(worldRenderer);
        worldRenderer.setWorld(world);
        return worldRenderer;
    }

    public static void clearWorldRenderers() {
        for (WorldRenderer worldRenderer : WORLD_RENDERERS) {
            worldRenderer.setWorld(null);
            // 1.7.10 has no chunk builder threads to stop
            worldRenderer.cleanUp();
        }
        WORLD_RENDERERS.clear();
    }

    @Nullable
    private static WorldRenderer getWorldRenderer(@Nullable ClientWorld world) {
        for (WorldRenderer worldRenderer : WORLD_RENDERERS) {
            if (getWorld(worldRenderer) == world) {
                return worldRenderer;
            }
        }
        return null;
    }

    @Nullable
    private static WorldRenderer getClearableWorldRenderer() {
        for (WorldRenderer worldRenderer : WORLD_RENDERERS) {
            ClientWorld worldRendererWorld = getWorld(worldRenderer);
            if (worldRendererWorld != null && !SeedQueue.hasEntryMatching(entry -> {
                WorldPreviewProperties previewProperties = entry.getPreviewProperties();
                return previewProperties != null && previewProperties.world == worldRendererWorld;
            })) {
                return worldRenderer;
            }
        }
        return null;
    }

    @Nullable
    private static WorldRenderer getClearedWorldRenderer() {
        return getWorldRenderer(null);
    }

    private static void clearWorldRenderer(@Nullable WorldRenderer worldRenderer) {
        if (worldRenderer != null) {
            worldRenderer.setWorld(null);
        }
    }

    @Nullable
    private static ClientWorld getWorld(WorldRenderer worldRenderer) {
        return ((WorldRendererAccessor) worldRenderer).seedQueue$getWorld();
    }

    private static void startRenderingPreview() {
        MinecraftClient.getInstance().width = SeedQueue.config.simulatedWindowSize.width();
        MinecraftClient.getInstance().height = SeedQueue.config.simulatedWindowSize.height();
    }

    private static void stopRenderingPreview() {
        MinecraftClient.getInstance().width = Display.getWidth();
        MinecraftClient.getInstance().height = Display.getHeight();
    }
}
