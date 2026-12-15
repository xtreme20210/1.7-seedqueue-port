package me.contaria.seedqueue.mixin.included.worldpreview.server;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.mixin.included.worldpreview.accessor.EntityTrackerAccessor;
import me.contaria.seedqueue.mixin.included.worldpreview.accessor.TrackedEntityInstanceAccessor;
import me.contaria.seedqueue.worldpreview.WorldPreviewProperties;
import me.contaria.seedqueue.worldpreview.interfaces.WPServerChunkProvider;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TrackedEntityInstance;
import net.minecraft.entity.attribute.EntityAttributeContainer;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.ControllablePlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.packet.s2c.play.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ServerChunkProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.*;

@Mixin(ServerChunkProvider.class)
public abstract class ServerChunkProviderMixin implements WPServerChunkProvider {
    @Shadow
    private ServerWorld world;
    @Shadow
    private List<Chunk> chunks;

    @Unique
    private final Set<Long> sentChunks = new HashSet<>();
    @Unique
    private final Set<Long> sentEmptyChunks = new HashSet<>();
    @Unique
    private final Set<Integer> sentEntities = new HashSet<>();

    // adding this constructor fixes a weird mixin bug
    // with merging the field initializers
    public ServerChunkProviderMixin() {
    }

    @Unique
    private List<Packet> processChunk(Chunk chunk) {
        long id = ChunkPos.getIdFromCoords(chunk.chunkX, chunk.chunkZ);
        if (this.sentChunks.contains(id)) {
            return Collections.emptyList();
        }

        List<Packet> chunkPackets = new ArrayList<>();

        chunkPackets.add(new ChunkDataS2CPacket(chunk, true, 65535));
        for (Object object : chunk.blockEntities.values()) {
            Packet packet = ((BlockEntity) object).getPacket();
            if (packet != null) {
                chunkPackets.add(packet);
            }
        }

        this.sentChunks.add(id);

        return chunkPackets;
    }

    @Unique
    private void sendData(Queue<Packet> packetQueue, ControllablePlayerEntity player, Chunk chunk) {
        int playerChunkX = MathHelper.floor(player.x) >> 4;
        int playerChunkZ = MathHelper.floor(player.z) >> 4;
        if (Math.max(Math.abs(chunk.chunkX - playerChunkX), Math.abs(chunk.chunkZ - playerChunkZ)) > SeedQueue.config.previewChunkDistance) {
            return;
        }

        List<Packet> chunkPackets = this.processChunk(chunk);

        List<Packet> entityPackets = new ArrayList<>();
        for (List<?> entities : chunk.entities) {
            for (Object entity : entities) {
                entityPackets.addAll(this.processEntity((Entity) entity));
            }
        }

        if (!entityPackets.isEmpty() && chunkPackets.isEmpty()) {
            long id = ChunkPos.getIdFromCoords(chunk.chunkX, chunk.chunkZ);
            if (!this.sentChunks.contains(id) && this.sentEmptyChunks.add(id)) {
                chunkPackets = Collections.singletonList(this.createEmptyChunkPacket(chunk));
            }
        }

        packetQueue.addAll(chunkPackets);
        packetQueue.addAll(entityPackets);
    }

    @Unique
    private List<Packet> processEntity(Entity entity) {
        int id = entity.getEntityId();
        if (this.sentEntities.contains(id)) {
            return Collections.emptyList();
        }

        // see TrackedEntityInstance#method_2184
        TrackedEntityInstance instance = (TrackedEntityInstance) ((EntityTrackerAccessor) this.world.getEntityTracker()).worldpreview$getTrackedEntityIds().get(id);

        if (instance == null) {
            return Collections.emptyList();
        }

        TrackedEntityInstanceAccessor accessor = (TrackedEntityInstanceAccessor) instance;

        List<Packet> entityPackets = new ArrayList<>();

        Packet spawnPacket = accessor.worldpreview$createSpawnPacket();
        entityPackets.add(spawnPacket);

        if (!entity.getDataTracker().isEmpty()) {
            entityPackets.add(new EntityTrackerUpdateS2CPacket(id, entity.getDataTracker(), true));
        }
        // 1.7.10 has no UpdateEntityNbtS2CPacket
        if (entity instanceof LivingEntity) {
            EntityAttributeContainer entityAttributeContainer = (EntityAttributeContainer) ((LivingEntity) entity).getAttributeContainer();
            Collection<?> collection = entityAttributeContainer.buildTrackedAttributesCollection();
            if (!collection.isEmpty()) {
                entityPackets.add(new EntityAttributesS2CPacket(id, collection));
            }
        }
        if (accessor.worldpreview$shouldTrackVelocity() && !(spawnPacket instanceof MobSpawnS2CPacket)) {
            entityPackets.add(new EntityVelocityUpdateS2CPacket(id, entity.velocityX, entity.velocityY, entity.velocityZ));
        }
        if (entity.vehicle != null) {
            entityPackets.add(new EntityAttachS2CPacket(0, entity, entity.vehicle));
        }
        if (entity instanceof MobEntity && ((MobEntity) entity).getLeashOwner() != null) {
            entityPackets.add(new EntityAttachS2CPacket(1, entity, ((MobEntity) entity).getLeashOwner()));
        }
        if (entity instanceof LivingEntity) {
            for (int i = 0; i < 5; i++) {
                ItemStack itemStack = ((LivingEntity) entity).getMainSlot(i);
                if (itemStack != null) {
                    entityPackets.add(new EntityEquipmentUpdateS2CPacket(id, i, itemStack));
                }
            }
        }
        if (entity instanceof PlayerEntity) {
            PlayerEntity playerEntity = (PlayerEntity) entity;
            if (playerEntity.isSleeping()) {
                entityPackets.add(new BedSleepS2CPacket(playerEntity, MathHelper.floor(entity.x), MathHelper.floor(entity.y), MathHelper.floor(entity.z)));
            }
        }
        if (entity instanceof LivingEntity) {
            for (Object statusEffectInstance : ((LivingEntity) entity).getStatusEffectInstances()) {
                entityPackets.add(new EntityStatusEffectS2CPacket(id, (StatusEffectInstance) statusEffectInstance));
            }
        }

        // EntityS2CPacket.Rotate in 1.8.9
        entityPackets.add(new class_2030(id, (byte) MathHelper.floor(entity.yaw * 256.0f / 360.0f), (byte) MathHelper.floor(entity.pitch * 256.0f / 360.0f)));
        entityPackets.add(new EntitySetHeadYawS2CPacket(entity, (byte) MathHelper.floor(entity.getHeadRotation() * 256.0f / 360.0f)));

        this.sentEntities.add(id);
        return entityPackets;
    }

    @Unique
    private ChunkDataS2CPacket createEmptyChunkPacket(Chunk chunk) {
        Chunk empty = new Chunk(chunk.world, chunk.chunkX, chunk.chunkZ);
        empty.setBiomeArray(chunk.getBiomeArray());
        return new ChunkDataS2CPacket(empty, true, 65535);
    }

    @Override
    public void worldpreview$sendData(WorldPreviewProperties properties) {
        for (Chunk chunk : this.chunks) {
            this.sendData(properties.packetQueue, properties.player, chunk);
        }
    }
}
