package me.contaria.seedqueue.gui.wall;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Tessellator;
import org.lwjgl.opengl.GL11;

/**
 * One instance on the Wall Screen.
 * <p>
 * 1.7.10 has no WorldPreview, so this always works like 1.16 SeedQueue's chunkmap mode: the instance shows a map of
 * its 25x25 chunk spawn area filling in as the chunks are generated, and can be interacted with right away.
 */
public class SeedQueuePreview {
    /**
     * Color of a chunk that has not been generated yet, same as 1.16's empty chunk status.
     */
    private static final int CHUNK_EMPTY = 0x545454;
    /**
     * Color of a generated chunk, same as 1.16's full chunk status.
     */
    private static final int CHUNK_GENERATED = 0xFFFFFF;

    private final SeedQueueEntry seedQueueEntry;
    private final MinecraftClient client;

    private long cooldownStart = Long.MAX_VALUE;
    private boolean allowInteractions;

    public SeedQueuePreview(SeedQueueEntry seedQueueEntry) {
        this.seedQueueEntry = seedQueueEntry;
        this.client = MinecraftClient.getInstance();
    }

    /**
     * Renders the chunk map in the given area, in framebuffer pixels.
     *
     * @param textScale The scale for text, usually the GUI scale.
     */
    public void render(Layout.Pos pos, int textScale) {
        this.allowInteractions = true;

        int cellSize = Math.max(1, Math.min(pos.width, pos.height) * 3 / 5 / SeedQueueEntry.SPAWN_AREA_SIZE);
        int mapSize = cellSize * SeedQueueEntry.SPAWN_AREA_SIZE;
        int mapX = pos.x + (pos.width - mapSize) / 2;
        int mapY = pos.y + (pos.height - mapSize) / 2 + this.client.textRenderer.fontHeight * textScale;
        this.renderChunkMap(mapX, mapY, cellSize);

        if (!this.seedQueueEntry.isReady()) {
            String progress = Math.max(0, Math.min(100, this.seedQueueEntry.getProgressPercentage())) + "%";
            int textWidth = this.client.textRenderer.getStringWidth(progress) * textScale;
            int textY = mapY - (this.client.textRenderer.fontHeight + 4) * textScale;
            GL11.glPushMatrix();
            GL11.glTranslatef(pos.x + (pos.width - textWidth) / 2.0F, textY, 0.0F);
            GL11.glScalef(textScale, textScale, 1.0F);
            this.client.textRenderer.draw(progress, 0, 0, 0xFFFFFF, true);
            GL11.glPopMatrix();
        }
    }

    private void renderChunkMap(int x, int y, int cellSize) {
        int generated = this.seedQueueEntry.getGeneratedChunks();
        Tessellator tessellator = Tessellator.INSTANCE;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        tessellator.begin();
        for (int chunkX = 0; chunkX < SeedQueueEntry.SPAWN_AREA_SIZE; chunkX++) {
            for (int chunkZ = 0; chunkZ < SeedQueueEntry.SPAWN_AREA_SIZE; chunkZ++) {
                // chunks are generated x outer, z inner (see MinecraftServer#prepareWorlds)
                tessellator.color(chunkX * SeedQueueEntry.SPAWN_AREA_SIZE + chunkZ < generated ? CHUNK_GENERATED : CHUNK_EMPTY, 255);
                int x1 = x + chunkX * cellSize;
                int y1 = y + chunkZ * cellSize;
                tessellator.vertex(x1, y1 + cellSize, 0.0);
                tessellator.vertex(x1 + cellSize, y1 + cellSize, 0.0);
                tessellator.vertex(x1 + cellSize, y1, 0.0);
                tessellator.vertex(x1, y1, 0.0);
            }
        }
        tessellator.end();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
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
}
