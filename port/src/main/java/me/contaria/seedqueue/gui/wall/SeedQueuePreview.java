package me.contaria.seedqueue.gui.wall;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.compat.SeedQueuePreviewFrameBuffer;
import me.contaria.seedqueue.interfaces.SQWorldRenderer;
import me.contaria.seedqueue.worldpreview.WorldPreview;
import me.contaria.seedqueue.worldpreview.WorldPreviewProperties;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.resource.language.I18n;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.function.Consumer;

/**
 * One instance on the Wall Screen, ported from 1.8.9 SeedQueue.
 * <p>
 * 1.7.10 differences: there is no StandardSettings cache, no animated lock textures, and chunks are built on the
 * render thread until the deadline given by the Wall Screen, see {@link WorldPreviewProperties#buildChunks}.
 */
public class SeedQueuePreview extends DrawableHelper {
    private final SeedQueueWallScreen wall;
    private final SeedQueueEntry seedQueueEntry;
    private WorldPreviewProperties previewProperties;
    private WorldRenderer worldRenderer;

    private final MinecraftClient client;

    private final int width;
    private final int height;

    private final List<ButtonWidget> buttons;
    private final String seedString;

    private long cooldownStart = Long.MAX_VALUE;
    private boolean allowInteractions;
    private int lastPreviewFrame;

    public SeedQueuePreview(SeedQueueWallScreen wall, SeedQueueEntry seedQueueEntry) {
        this.wall = wall;
        this.seedQueueEntry = seedQueueEntry;

        this.client = MinecraftClient.getInstance();

        int scale = SeedQueue.config.calculateSimulatedScaleFactor(
                this.client.options.guiScale,
                this.client.options.forcesUnicodeFont
        );
        this.width = (int) Math.ceil((double) SeedQueue.config.simulatedWindowSize.width() / scale);
        this.height = (int) Math.ceil((double) SeedQueue.config.simulatedWindowSize.height() / scale);

        this.buttons = WorldPreviewProperties.createMenu(this.width, this.height);

        // 1.7.10 Atum has no seed provider, a set seed is configured in Atum.seed
        if (Atum.seed == null || Atum.seed.isEmpty()) {
            this.seedString = String.valueOf(seedQueueEntry.getLevelInfo().getSeed());
        } else {
            this.seedString = "Set Seed";
        }

        this.updatePreviewProperties();
    }

    private void updatePreviewProperties() {
        if (this.previewProperties == (this.previewProperties = this.seedQueueEntry.getPreviewProperties())) {
            return;
        }
        if (this.previewProperties != null) {
            this.worldRenderer = SeedQueueWallScreen.getOrCreateWorldRenderer(this.previewProperties.world);
        } else {
            this.worldRenderer = null;
        }
    }

    public void render() {
        this.updatePreviewProperties();

        this.wall.setOrtho(this.width, this.height);
        if (!this.isPreviewReady()) {
            SeedQueuePreview.renderBackground(this.width, this.height);
            if (this.previewProperties != null) {
                this.buildChunks();
            }
            this.renderLoading();
        } else {
            this.renderPreview();
            if (!this.seedQueueEntry.isReady()) {
                this.renderLoadingInCorner();
            }
            this.allowInteractions = true;
        }

        this.wall.resetOrtho();
    }

    private void renderPreview() {
        SeedQueuePreviewFrameBuffer frameBuffer = this.seedQueueEntry.getFrameBuffer();
        if (this.previewProperties != null) {
            if (this.shouldRedrawPreview()) {
                this.redrawPreview(frameBuffer);
            } else {
                this.buildChunks();
            }
        }
        this.wall.setOrtho(this.width, this.height);
        frameBuffer.draw(this.width, this.height);
    }

    private void redrawPreview(SeedQueuePreviewFrameBuffer frameBuffer) {
        frameBuffer.beginWrite();
        // 1.8.9 fills the preview with the light blue overlay it suppresses in WorldRenderer here,
        // 1.7.10 clears the framebuffer to the fog color in GameRenderer#renderWorld instead
        this.run(properties -> {
            // like GameRenderer#renderWorld called every frame in game, chunks are built until the deadline
            properties.buildChunks(this.wall.getBuildDeadline());
            properties.render(0, 0, this.buttons, this.width, this.height);
        });
        frameBuffer.endWrite();

        this.client.getFramebuffer().bind(false);
        this.wall.refreshViewport();
        this.lastPreviewFrame = this.wall.frame;
    }

    private void renderLoading() {
        String title = I18n.translate("menu.loadingLevel");
        this.client.textRenderer.draw(title, (this.width - this.client.textRenderer.getStringWidth(title)) / 2, this.height / 2 - 4 - 16, 16777215, true);

        String progress = this.getProgressText();
        this.client.textRenderer.draw(progress, (this.width - this.client.textRenderer.getStringWidth(progress)) / 2, this.height / 2 - 4 + 8, 16777215, true);

        if (this.seedString != null && !this.seedString.isEmpty()) {
            this.client.textRenderer.draw(this.seedString, (this.width - this.client.textRenderer.getStringWidth(this.seedString)) / 2, this.height / 2 - 4 - 40, 16777215, true);
        }
    }

    private void renderLoadingInCorner() {
        String title = I18n.translate("menu.loadingLevel");
        this.client.textRenderer.draw(title, 5, this.height - 5 - 9 - 24, 16777215, true);

        this.client.textRenderer.draw(this.getProgressText(), 5, this.height - 5 - 9, 16777215, true);

        if (this.seedString != null && !this.seedString.isEmpty()) {
            this.client.textRenderer.draw(this.seedString, 5, this.height - 5 - 9 - 40, 16777215, true);
        }
    }

    /**
     * 1.8.9 shows the server operation, 1.7.10's integrated server only sets it at the start of world generation,
     * so the generation progress is shown with it.
     */
    private String getProgressText() {
        return I18n.translate("menu.generatingTerrain") + " " + Math.max(0, Math.min(100, this.seedQueueEntry.getProgressPercentage())) + "%";
    }

    public void build() {
        this.updatePreviewProperties();
        if (this.previewProperties != null) {
            this.buildChunks();
        }
    }

    private void buildChunks() {
        long deadline = this.wall.getBuildDeadline();
        this.run(properties -> {
            properties.tickPackets();
            properties.tickEntities();
            properties.tickWorld();
            properties.buildChunks(deadline);
        });
    }

    private void run(Consumer<WorldPreviewProperties> consumer) {
        WorldRenderer worldRenderer = WorldPreview.worldRenderer;
        WorldPreviewProperties properties = WorldPreview.properties;
        try {
            WorldPreview.worldRenderer = this.worldRenderer;
            WorldPreview.properties = this.previewProperties;
            WorldPreview.properties.run(consumer);
        } finally {
            WorldPreview.worldRenderer = worldRenderer;
            WorldPreview.properties = properties;
        }
    }

    private boolean shouldRedrawPreview() {
        return this.lastPreviewFrame == 0 || this.wall.frame - this.lastPreviewFrame >= SeedQueue.config.wallFPS / SeedQueue.config.previewFPS;
    }

    private boolean isPreviewReady() {
        return this.seedQueueEntry.hasFrameBuffer() || (this.worldRenderer != null && this.getCompletedChunkCount() > 0);
    }

    /**
     * 1.8.9 parses the completed chunk count from {@code WorldRenderer#getChunksDebugString},
     * 1.7.10 only updates that count while rendering, so the built chunks are counted instead.
     */
    private int getCompletedChunkCount() {
        return ((SQWorldRenderer) this.worldRenderer).seedQueue$getCompletedChunkCount();
    }

    public boolean isRenderingReady() {
        return this.isPreviewReady();
    }

    public boolean areInteractionsAllowed() {
        return this.allowInteractions;
    }

    protected boolean canReset(boolean ignoreLock, boolean ignoreResetCooldown) {
        return this.allowInteractions && (!this.seedQueueEntry.isLocked() || ignoreLock) && (this.isCooldownReady() || ignoreResetCooldown) && !this.seedQueueEntry.isLoaded();
    }

    protected void resetCooldown() {
        this.cooldownStart = Long.MAX_VALUE;
    }

    protected void populateCooldownStart(long cooldownStart) {
        if (this.allowInteractions && this.cooldownStart == Long.MAX_VALUE) {
            this.cooldownStart = cooldownStart;
        }
    }

    private boolean isCooldownReady() {
        return System.currentTimeMillis() - this.cooldownStart >= SeedQueue.config.resetCooldown;
    }

    public SeedQueueEntry getSeedQueueEntry() {
        return this.seedQueueEntry;
    }

    // see Screen#renderBackground
    public static void renderBackground(int width, int height) {
        Tessellator tessellator = Tessellator.INSTANCE;
        MinecraftClient.getInstance().getTextureManager().bindTexture(OPTIONS_BACKGROUND_TEXTURE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        tessellator.begin();
        tessellator.color(4210752);
        tessellator.vertex(0.0, height, 0.0, 0.0, height / 32.0F);
        tessellator.vertex(width, height, 0.0, width / 32.0F, height / 32.0F);
        tessellator.vertex(width, 0.0, 0.0, width / 32.0F, 0.0);
        tessellator.vertex(0.0, 0.0, 0.0, 0.0, 0.0);
        tessellator.end();
    }
}
