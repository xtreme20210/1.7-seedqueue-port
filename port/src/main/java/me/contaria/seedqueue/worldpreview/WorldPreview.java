package me.contaria.seedqueue.worldpreview;

import me.contaria.seedqueue.mixin.included.worldpreview.accessor.ClientPlayNetworkHandlerAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.ControllablePlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.Packet;
import net.minecraft.network.packet.s2c.play.*;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ServerScoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.GameMode;
import net.minecraft.world.level.LevelInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Ported from the WorldPreview included in 1.8.9 SeedQueue.
 * <p>
 * Creates a client world for a queued server, which the server fills by queueing the packets a joining player would
 * receive (see the WorldPreview ServerChunkProviderMixin). The Wall Screen applies them and renders the world.
 */
public class WorldPreview {
    public static final Logger LOGGER = LogManager.getLogger();

    public static WorldRenderer worldRenderer;
    public static WorldPreviewProperties properties;

    public static boolean renderingPreview;

    @SuppressWarnings("unchecked")
    public static WorldPreviewProperties configure(ServerWorld serverWorld, int perspective) {
        MinecraftClient client = MinecraftClient.getInstance();
        MinecraftServer server = serverWorld.getServer();

        WPFakeServerPlayerEntity fakePlayer = new WPFakeServerPlayerEntity(
                server,
                serverWorld,
                client.getSession().getProfile(),
                new ServerPlayerInteractionManager(serverWorld)
        );

        ClientPlayNetworkHandler networkHandler = new ClientPlayNetworkHandler(
                client,
                null,
                null
        );
        ClientPlayerInteractionManager interactionManager = new ClientPlayerInteractionManager(
                client,
                networkHandler
        );

        ClientWorld world = new ClientWorld(
                networkHandler,
                new LevelInfo(serverWorld.getLevelProperties()),
                serverWorld.dimension.dimensionType,
                serverWorld.field_7173,
                client.profiler
        );
        ControllablePlayerEntity player = interactionManager.method_1232(
                world,
                null
        );

        // 1.7.10: the client player's y is at eye height (see Entity#refreshPositionAndAngles), copyPosition handles that
        player.copyPosition(fakePlayer);
        // avoid the ClientPlayer being removed from previews on id collisions by setting its entityId
        // to the ServerPlayer's as would be done in the ClientPlayNetworkHandler
        player.setEntityId(fakePlayer.getEntityId());
        // copy the inventory from the server player, for mods like icarus to render given items on preview
        player.inventory.deserialize(fakePlayer.inventory.serialize(new NbtList()));
        player.inventory.selectedSlot = fakePlayer.inventory.selectedSlot;
        // reset the randomness introduced to the yaw in LivingEntity#<init>
        player.headYaw = player.yaw = 0.0F;
        // 1.7.10 addition: the game sets the input after creating its player (see MinecraftClient#connect),
        // OptiFine's WorldRenderer#method_1375 (updateRenderers) reads it to check if the player is moving
        player.input = new Input();

        GameMode gameMode = GameMode.NOT_SET;

        // This part is not actually relevant for previewing new worlds,
        // I just personally like the idea of worldpreview principally being able to work on old worlds as well
        // same with sending world info and scoreboard data
        NbtCompound playerData = server.getPlayerManager().getUserData();
        if (playerData != null) {
            player.fromNbt(playerData);
            // see ServerPlayerEntity#readCustomDataFromNbt
            if (!server.shouldForceGameMode() && playerData.contains("playerGameType", 99)) {
                gameMode = GameMode.setGameModeWithId(playerData.getInt("playerGameType"));
            }
        }

        Queue<Packet> packetQueue = new LinkedBlockingQueue<>();
        packetQueue.add(new PlayerListS2CPacket(fakePlayer.getTranslationKey(), true, 1000));
        packetQueue.add(new GameStateChangeS2CPacket(3, (gameMode != GameMode.NOT_SET ? gameMode : server.method_3026()).getGameModeId()));

        // see PlayerManager#sendWorldInfo
        packetQueue.add(new WorldTimeUpdateS2CPacket(serverWorld.getLastUpdateTime(), serverWorld.getTimeOfDay(), serverWorld.getGameRules().getBoolean("doDaylightCycle")));
        BlockPos spawnPos = serverWorld.getWorldSpawnPos();
        packetQueue.add(new PlayerSpawnPositionS2CPacket(spawnPos.x, spawnPos.y, spawnPos.z));
        if (serverWorld.isRaining()) {
            packetQueue.add(new GameStateChangeS2CPacket(1, 0.0F));
            packetQueue.add(new GameStateChangeS2CPacket(7, serverWorld.getRainGradient(1.0F)));
            packetQueue.add(new GameStateChangeS2CPacket(8, serverWorld.getThunderGradient(1.0F)));
        }

        // see PlayerManager#sendScoreboard
        ServerScoreboard scoreboard = (ServerScoreboard) serverWorld.getScoreboard();
        Set<ScoreboardObjective> set = new HashSet<>();
        for (Team team : (Iterable<Team>) scoreboard.getTeams()) {
            packetQueue.add(new TeamS2CPacket(team, 0));
        }
        for (int i = 0; i < 3; ++i) {
            ScoreboardObjective scoreboardObjective = scoreboard.getObjectiveForSlot(i);
            if (scoreboardObjective == null || set.contains(scoreboardObjective)) {
                continue;
            }
            for (Packet packet : (Iterable<Packet>) scoreboard.createChangePackets(scoreboardObjective)) {
                packetQueue.add(packet);
            }
            set.add(scoreboardObjective);
        }

        // 1.7.10 has no player model parts

        // set cape to player position
        player.capeX = player.prevCapeX = player.x;
        player.capeY = player.prevCapeY = player.y;
        player.capeZ = player.prevCapeZ = player.z;

        // set player chunk coordinates,
        // usually these get set when adding the entity to a chunk,
        // however the chunk the player is in is not actually loaded yet
        player.chunkX = MathHelper.floor(player.x / 16.0);
        player.chunkY = MathHelper.clamp(MathHelper.floor(player.y / 16.0), 0, 16);
        player.chunkZ = MathHelper.floor(player.z / 16.0);

        ((ClientPlayNetworkHandlerAccessor) networkHandler).worldpreview$setWorld(world);

        return new WorldPreviewProperties(world, player, interactionManager, packetQueue, perspective);
    }
}
