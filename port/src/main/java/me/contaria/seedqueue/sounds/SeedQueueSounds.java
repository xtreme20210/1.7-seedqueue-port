package me.contaria.seedqueue.sounds;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.util.Identifier;

/**
 * Wall Screen sounds, defined in assets/seedqueue/sounds.json. Resource packs can add sounds to the events that are
 * empty by default; an event without sounds counts as missing, like in 1.16 SeedQueue.
 */
public final class SeedQueueSounds {
    public static final Identifier PLAY_INSTANCE = id("play_instance");
    public static final Identifier LOCK_INSTANCE = id("lock_instance");
    public static final Identifier RESET_INSTANCE = id("reset_instance");
    public static final Identifier RESET_ALL = id("reset_all");
    public static final Identifier RESET_COLUMN = id("reset_column");
    public static final Identifier RESET_ROW = id("reset_row");
    public static final Identifier SCHEDULE_JOIN = id("schedule_join");
    public static final Identifier SCHEDULE_ALL = id("schedule_all");
    public static final Identifier SCHEDULED_JOIN_WARNING = id("scheduled_join_warning");
    public static final Identifier START_BENCHMARK = id("start_benchmark");
    public static final Identifier FINISH_BENCHMARK = id("finish_benchmark");
    public static final Identifier OPEN_WALL = id("open_wall");
    public static final Identifier BYPASS_WALL = id("bypass_wall");

    private SeedQueueSounds() {
    }

    private static Identifier id(String path) {
        return new Identifier("seedqueue", path);
    }

    /**
     * @return False if the sound event has no sounds.
     */
    public static boolean play(Identifier sound) {
        return play(sound, 0);
    }

    /**
     * @param delay The delay in ticks.
     * @return False if the sound event has no sounds.
     */
    public static boolean play(Identifier sound, int delay) {
        SoundManager manager = MinecraftClient.getInstance().getSoundManager();
        WeightedSoundSet soundSet = manager.get(sound);
        if (soundSet == null || soundSet.getWeight() <= 0) {
            return false;
        }
        PositionedSoundInstance instance = PositionedSoundInstance.method_7051(sound);
        if (delay > 0) {
            manager.play(instance, delay);
        } else {
            manager.play(instance);
        }
        return true;
    }
}
