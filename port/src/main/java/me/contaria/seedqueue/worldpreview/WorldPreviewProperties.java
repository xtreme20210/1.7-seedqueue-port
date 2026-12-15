package me.contaria.seedqueue.worldpreview;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.interfaces.SQWorldRenderer;
import me.contaria.seedqueue.mixin.included.worldpreview.accessor.ClientWorldAccessor;
import me.contaria.seedqueue.mixin.included.worldpreview.accessor.EntityAccessor;
import me.contaria.seedqueue.mixin.included.worldpreview.accessor.GameRendererAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.render.*;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ControllablePlayerEntity;
import net.minecraft.network.Packet;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.network.packet.s2c.play.MobSpawnS2CPacket;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.profiler.Profiler;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.function.Consumer;

/**
 * Ported from the WorldPreview included in 1.8.9 SeedQueue.
 * <p>
 * 1.7.10 differences: there is no GlStateManager (GL11 is called directly), and chunks are not built on worker
 * threads but on the render thread by {@code WorldRenderer#method_1375} (updateRenderers), see {@link #buildChunks}.
 */
public class WorldPreviewProperties extends DrawableHelper {
    public final ClientWorld world;
    public final ControllablePlayerEntity player;
    public final ClientPlayerInteractionManager interactionManager;
    public final Queue<Packet> packetQueue;
    private final int perspective;

    public WorldPreviewProperties(ClientWorld world, ControllablePlayerEntity player, ClientPlayerInteractionManager interactionManager, Queue<Packet> packetQueue, int perspective) {
        this.world = world;
        this.player = player;
        this.interactionManager = interactionManager;
        this.packetQueue = packetQueue;
        this.perspective = perspective;
    }

    /**
     * Sets {@link WorldPreview} properties to the values stored in this {@link WorldPreviewProperties}.
     */
    public void run(Consumer<WorldPreviewProperties> consumer) {
        MinecraftClient client = MinecraftClient.getInstance();

        WorldRenderer mcWorldRenderer = client.worldRenderer;
        ControllablePlayerEntity mcPlayer = client.field_3805;
        ClientWorld mcWorld = client.world;
        LivingEntity mcCameraEntity = client.field_6279;
        ClientPlayerInteractionManager mcInteractionManager = client.interactionManager;
        int mcPerspective = client.options.perspective;
        // 1.7.10 addition: GameRenderer#renderWorld updates the crosshair target of the client
        BlockHitResult mcResult = client.result;
        Entity mcTargetedEntity = client.targetedEntity;

        try {
            WorldPreview.renderingPreview = true;

            client.worldRenderer = WorldPreview.worldRenderer;
            client.field_3805 = this.player;
            client.world = this.world;
            client.field_6279 = this.player;
            client.interactionManager = this.interactionManager;
            client.options.perspective = this.perspective;

            consumer.accept(this);
        } finally {
            WorldPreview.renderingPreview = false;

            client.worldRenderer = mcWorldRenderer;
            client.field_3805 = mcPlayer;
            client.world = mcWorld;
            client.field_6279 = mcCameraEntity;
            client.interactionManager = mcInteractionManager;
            client.options.perspective = mcPerspective;
            client.result = mcResult;
            client.targetedEntity = mcTargetedEntity;
        }
    }

    public void render(int mouseX, int mouseY, List<ButtonWidget> buttons, int width, int height) {
        this.tickPackets();
        this.tickEntities();
        this.tickWorld();
        this.renderWorld();
        this.renderHud();
        this.renderMenu(mouseX, mouseY, buttons, width, height);
    }

    public void tickPackets() {
        Profiler profiler = MinecraftClient.getInstance().profiler;
        int dataLimit = this.getDataLimit();
        int applied = 0;

        profiler.swap("tick_packets");
        while (this.shouldApplyPacket(this.packetQueue.peek(), dataLimit, applied++)) {
            Packet packet = Objects.requireNonNull(this.packetQueue.poll());
            profiler.push(packet.getClass().getSimpleName());
            packet.apply(this.player.field_1667);
            profiler.pop();
        }
    }

    public void tickWorld() {
        Profiler profiler = MinecraftClient.getInstance().profiler;
        ClientWorldAccessor world = (ClientWorldAccessor) this.world;

        profiler.swap("chunkCache");
        world.worldpreview$getClientChunkCache().tickChunks();
        profiler.swap("blocks");
        world.worldpreview$tickBlocks();
    }

    protected boolean shouldApplyPacket(Packet packet, int dataLimit, int applied) {
        return packet != null && (dataLimit >= 100 || dataLimit > applied || !this.canStopAtPacket(packet));
    }

    protected boolean canStopAtPacket(Packet packet) {
        return packet instanceof ChunkDataS2CPacket || packet instanceof MobSpawnS2CPacket || packet instanceof EntitySpawnS2CPacket;
    }

    protected int getDataLimit() {
        return SeedQueue.config.previewDataLimit;
    }

    public void tickEntities() {
        Profiler profiler = MinecraftClient.getInstance().profiler;

        profiler.swap("spawn_player");
        if (!this.world.loadedEntities.contains(this.player)) {
            this.world.spawnEntity(this.player);
        }
        profiler.swap("tick_new_entities");
        for (Object object : this.world.loadedEntities) {
            Entity entity = (Entity) object;
            if (!((EntityAccessor) entity).worldpreview$isFirstUpdate() || entity.vehicle != null && ((EntityAccessor) entity.vehicle).worldpreview$isFirstUpdate()) {
                continue;
            }
            this.tickEntity(entity);
            for (Entity passenger : this.getPassengersDeep(entity)) {
                this.tickEntity(passenger);
            }
        }
    }

    private List<Entity> getPassengersDeep(Entity entity) {
        List<Entity> passengers = new ArrayList<>();
        while (entity.rider != null) {
            passengers.add(entity.rider);
            entity = entity.rider;
        }
        return passengers;
    }

    private void tickEntity(Entity entity) {
        Profiler profiler = MinecraftClient.getInstance().profiler;
        profiler.push(entity.getClass().getSimpleName());
        if (entity.vehicle != null) {
            entity.vehicle.updatePassengerPosition();
            entity.updatePositionAndAngles(entity.x, entity.y, entity.z, entity.yaw, entity.pitch);
        }
        entity.baseTick();
        profiler.pop();
    }

    public void renderWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        Profiler profiler = client.profiler;

        profiler.swap("render_preview");

        GL11.glClear(256);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, client.width, client.height, 0.0, 1000.0, 3000.0);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, 0.0F);

        profiler.push("light_map");
        ((GameRendererAccessor) client.gameRenderer).worldpreview$tickLightmap();
        profiler.swap("render_world");
        // limitTime = now: GameRenderer#renderWorld calls WorldRenderer#method_1375 (updateRenderers) only once,
        // chunks are built by buildChunks instead
        client.gameRenderer.renderWorld(1.0F, System.nanoTime());
        profiler.pop();

        GL11.glClear(256);
    }

    public void buildChunks(long deadline) {
        MinecraftClient client = MinecraftClient.getInstance();
        Profiler profiler = client.profiler;

        profiler.swap("build_preview");

        GL11.glClear(256);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, client.width, client.height, 0.0, 1000.0, 3000.0);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, 0.0F);

        this.buildChunksInternal(deadline);

        GL11.glClear(256);
    }

    /**
     * 1.8.9 sets up the terrain and uploads the chunks built by the chunk builder threads.
     * 1.7.10 builds the chunks on the render thread: this sets up the camera and frustum like
     * {@code GameRenderer#renderWorld}, moves the chunk renderers to the player (done in {@code WorldRenderer#method_1374}
     * in vanilla, which only runs when rendering) and builds chunks until the deadline, visible chunks first.
     */
    private void buildChunksInternal(long deadline) {
        MinecraftClient client = MinecraftClient.getInstance();
        Profiler profiler = client.profiler;

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(516, 0.5F);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glClear(256);

        profiler.push("camera");
        ((GameRendererAccessor) client.gameRenderer).worldpreview$setupCamera(1.0f, 0);
        Camera.update(client.field_3805, client.options.perspective == 2);

        profiler.swap("frustum");
        Frustum.getInstance();

        profiler.swap("culling");
        CullingCameraView cameraView = new CullingCameraView();
        LivingEntity entity = client.field_6279;
        cameraView.setPos(entity.x, entity.y, entity.z);

        GL11.glShadeModel(7425);

        profiler.swap("prepareterrain");
        client.getTextureManager().bindTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEX);
        DiffuseLighting.disable();
        profiler.swap("terrain_setup");
        ((SQWorldRenderer) client.worldRenderer).seedQueue$updateCameraPosition(entity);
        client.worldRenderer.method_1373(cameraView, 1.0F);
        profiler.swap("updatechunks");
        //noinspection StatementWithEmptyBody
        while (!client.worldRenderer.method_1375(entity, false) && System.nanoTime() < deadline) {
        }

        profiler.pop();

        GL11.glShadeModel(7424);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glClear(256);
    }

    public void renderHud() {
        MinecraftClient client = MinecraftClient.getInstance();
        Profiler profiler = client.profiler;

        GL11.glClear(256);
        client.gameRenderer.setupHudMatrixMode();

        profiler.push("ingame_hud");
        GL11.glAlphaFunc(516, 0.1F);
        client.inGameHud.method_979(0.0F, false, 0, 0);
        profiler.pop();

        GL11.glClear(256);
    }

    public void renderMenu(int mouseX, int mouseY, List<ButtonWidget> buttons, int width, int height) {
        this.fillGradient(0, 0, width, height + 1, -1072689136, -804253680);
        for (ButtonWidget button : buttons) {
            button.render(MinecraftClient.getInstance(), mouseX, mouseY);
        }
    }

    public static List<ButtonWidget> createMenu(int width, int height) {
        List<ButtonWidget> buttons = new ArrayList<>();
        int i = -16;
        buttons.add(new ButtonWidget(1, width / 2 - 100, height / 4 + 120 + i, I18n.translate("menu.returnToMenu")));
        buttons.add(new ButtonWidget(4, width / 2 - 100, height / 4 + 24 + i, I18n.translate("menu.returnToGame")));
        buttons.add(new ButtonWidget(0, width / 2 - 100, height / 4 + 96 + i, 98, 20, I18n.translate("menu.options")));
        buttons.add(new ButtonWidget(7, width / 2 + 2, height / 4 + 96 + i, 98, 20, I18n.translate("menu.shareToLan")));
        buttons.add(new ButtonWidget(5, width / 2 - 100, height / 4 + 48 + i, 98, 20, I18n.translate("gui.achievements")));
        buttons.add(new ButtonWidget(6, width / 2 + 2, height / 4 + 48 + i, 98, 20, I18n.translate("gui.stats")));
        return buttons;
    }

    public int getPerspective() {
        return this.perspective;
    }
}
