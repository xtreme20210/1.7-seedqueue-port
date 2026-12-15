package me.contaria.seedqueue.compat;

import com.mojang.blaze3d.platform.GLX;
import me.contaria.seedqueue.SeedQueue;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.Tessellator;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Wrapper for Minecrafts {@link Framebuffer} storing a previews last drawn image.
 * <p>
 * Ported from 1.8.9 SeedQueue, 1.7.10 has no GlStateManager so GL11 is called directly.
 */
public class SeedQueuePreviewFrameBuffer {
    private static final List<Framebuffer> FRAMEBUFFER_POOL = new ArrayList<>();

    private final Framebuffer framebuffer;

    public SeedQueuePreviewFrameBuffer() {
        if (FRAMEBUFFER_POOL.isEmpty()) {
            this.framebuffer = new Framebuffer(
                    SeedQueue.config.simulatedWindowSize.width(),
                    SeedQueue.config.simulatedWindowSize.height(),
                    true
            );
        } else {
            this.framebuffer = FRAMEBUFFER_POOL.remove(0);
        }
    }

    public void beginWrite() {
        this.framebuffer.bind(true);
    }

    public void endWrite() {
        this.framebuffer.unbind();
    }

    /**
     * Draws the internal {@link Framebuffer} without setting the ortho projection and viewport.
     */
    public void draw(int width, int height) {
        if (!GLX.supportsFbo()) {
            return;
        }

        GL11.glColorMask(true, true, true, false);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        this.framebuffer.beginRead();
        Tessellator tessellator = Tessellator.INSTANCE;
        tessellator.begin();
        tessellator.color(0xFFFFFF, 255);
        tessellator.vertex(0.0, height, 0.0, 0.0, 0.0);
        tessellator.vertex(width, height, 0.0, 1.0, 0.0);
        tessellator.vertex(width, 0.0, 0.0, 1.0, 1.0);
        tessellator.vertex(0.0, 0.0, 0.0, 0.0, 1.0);
        tessellator.end();
        this.framebuffer.endRead();

        GL11.glDepthMask(true);
        GL11.glColorMask(true, true, true, true);
    }

    public void discard() {
        FRAMEBUFFER_POOL.add(this.framebuffer);
    }

    public static void clearFramebufferPool() {
        for (Framebuffer framebuffer : FRAMEBUFFER_POOL) {
            framebuffer.delete();
        }
        FRAMEBUFFER_POOL.clear();
    }
}
