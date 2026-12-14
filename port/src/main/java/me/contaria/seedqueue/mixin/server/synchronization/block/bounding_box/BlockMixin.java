package me.contaria.seedqueue.mixin.server.synchronization.block.bounding_box;

import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.MinecraftServer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

/**
 * Ported from 1.8.9 SeedQueue: the client and the played server share the bounding box fields of the Block singletons
 * like in vanilla, queued servers get their own bounding boxes so they can't affect them.
 * <p>
 * 1.7.10 differences: 1.8.9 SeedQueue stops writing the real fields, so every reader has to be redirected. Here the
 * real fields are kept equal to the main bounding box, so a reader that isn't redirected (client-only rendering code)
 * still sees the right values. 1.7.10 MinecraftServer has no isOnThread, a queued server's thread is recognized through
 * MinecraftServer#getServer (thread-local, see get_server/MinecraftServerMixin).
 */
@Mixin(Block.class)
public abstract class BlockMixin {
    @Shadow
    protected double boundingBoxMinX;
    @Shadow
    protected double boundingBoxMinY;
    @Shadow
    protected double boundingBoxMinZ;
    @Shadow
    protected double boundingBoxMaxX;
    @Shadow
    protected double boundingBoxMaxY;
    @Shadow
    protected double boundingBoxMaxZ;

    /**
     * The initial bounding box used to initialize thread-local bounding boxes.
     */
    @Unique
    private double[] initialBoundingBox;
    /**
     * The bounding box used by the client and the currently active server.
     */
    @Unique
    private double[] mainBoundingBox;
    /**
     * The thread-local bounding boxes used by queued servers.
     * If this is null, initialBoundingBox is used instead.
     */
    @Unique
    protected volatile ThreadLocal<double[]> threadedBoundingBox;

    /**
     * @author contaria
     * @reason Fully replace bounding box fields to replicate the behaviour where client and server share
     * the same fields in an unsafe manner without allowing servers in queue to affect them.
     */
    @Overwrite
    public final void setBoundingBox(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        if (this.initialBoundingBox == null) {
            this.initialBoundingBox = new double[]{minX, minY, minZ, maxX, maxY, maxZ};
            this.mainBoundingBox = new double[]{minX, minY, minZ, maxX, maxY, maxZ};
            this.writeFields(this.mainBoundingBox);
            return;
        }
        this.setThreadedBoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXYBounds",
                    "isVecWithinXZBounds",
                    "getMinX"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMinX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinX(Block block) {
        return this.getThreadedBoundingBox()[0];
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXYBounds",
                    "isVecWithinYZBounds",
                    "getMinY"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMinY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinY(Block block) {
        return this.getThreadedBoundingBox()[1];
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXZBounds",
                    "isVecWithinYZBounds",
                    "getMinZ"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMinZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMinZ(Block block) {
        return this.getThreadedBoundingBox()[2];
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXYBounds",
                    "isVecWithinXZBounds",
                    "getMaxX"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMaxX:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxX(Block block) {
        return this.getThreadedBoundingBox()[3];
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXYBounds",
                    "isVecWithinYZBounds",
                    "getMaxY"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMaxY:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxY(Block block) {
        return this.getThreadedBoundingBox()[4];
    }

    @Redirect(
            method = {
                    "getBoundingBox",
                    "getRenderBoundingBox",
                    "method_414",
                    "shouldRenderSide",
                    "isVecWithinXZBounds",
                    "isVecWithinYZBounds",
                    "getMaxZ"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/block/Block;boundingBoxMaxZ:D",
                    opcode = Opcodes.GETFIELD
            )
    )
    private double getThreadedMaxZ(Block block) {
        return this.getThreadedBoundingBox()[5];
    }

    /**
     * @return True if the current thread uses the main bounding box: everything except queued servers.
     */
    @Unique
    private static boolean usesMainBoundingBox() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.method_6640()) {
            return true;
        }
        MinecraftServer server = MinecraftServer.getServer();
        return server == null || server == client.getServer();
    }

    @Unique
    protected double[] getThreadedBoundingBox() {
        if (this.threadedBoundingBox == null) {
            return this.initialBoundingBox;
        }
        if (usesMainBoundingBox()) {
            return this.mainBoundingBox;
        }
        return this.threadedBoundingBox.get();
    }

    @Unique
    protected double[] getOrCreateThreadedBoundingBox() {
        if (this.threadedBoundingBox == null) {
            synchronized (this) {
                if (this.threadedBoundingBox == null) {
                    this.threadedBoundingBox = ThreadLocal.withInitial(() -> Arrays.copyOf(this.initialBoundingBox, 6));
                }
            }
        }
        return this.getThreadedBoundingBox();
    }

    @Unique
    protected final void setThreadedBoundingBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double[] boundingBox = this.getOrCreateThreadedBoundingBox();
        boundingBox[0] = minX;
        boundingBox[1] = minY;
        boundingBox[2] = minZ;
        boundingBox[3] = maxX;
        boundingBox[4] = maxY;
        boundingBox[5] = maxZ;
        if (boundingBox == this.mainBoundingBox) {
            this.writeFields(boundingBox);
        }
    }

    /**
     * 1.7.10: sets one value of the current thread's bounding box, for subclasses that write the fields directly.
     */
    @Unique
    protected final void setThreadedBoundingBoxValue(int index, double value) {
        double[] boundingBox = this.getOrCreateThreadedBoundingBox();
        boundingBox[index] = value;
        if (boundingBox == this.mainBoundingBox) {
            this.writeFields(boundingBox);
        }
    }

    /**
     * 1.7.10: keeps the real fields equal to the main bounding box.
     */
    @Unique
    private void writeFields(double[] boundingBox) {
        this.boundingBoxMinX = boundingBox[0];
        this.boundingBoxMinY = boundingBox[1];
        this.boundingBoxMinZ = boundingBox[2];
        this.boundingBoxMaxX = boundingBox[3];
        this.boundingBoxMaxY = boundingBox[4];
        this.boundingBoxMaxZ = boundingBox[5];
    }
}
