package me.contaria.seedqueue;

import com.google.gson.*;
import me.contaria.seedqueue.keybindings.SeedQueueKeyBindings;
import me.contaria.seedqueue.keybindings.SeedQueueMultiKeyBinding;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * SeedQueue's config, with the same options, defaults and bounds as 1.8.9 SeedQueue
 * (without the WorldPreview options, 1.7.10 has no WorldPreview).
 * <p>
 * 1.8.9 SeedQueue stores its config through SpeedrunAPI, which has no 1.7.10 version, so it is a plain JSON file here:
 * config/seedqueue.json. Wall key bindings are stored in it under "keyBindings", keyed by translation key, like 1.8.9.
 */
public class SeedQueueConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File FILE = new File("config", "seedqueue.json");

    // queue
    public int maxCapacity = 0;
    public int maxConcurrently = 1;
    public int maxConcurrently_onWall = 1;

    // wall
    public boolean useWall = false;
    public int rows = 2;
    public int columns = 2;
    public int resetCooldown = 150;
    public boolean bypassWall = false;
    public boolean smartSwitch = false;

    // performance
    public int wallFPS = 60;
    public int preparingPreviews = -1; // auto
    public boolean reduceLevelList = true;

    // threading
    public int seedQueueThreadPriority = Thread.NORM_PRIORITY;
    public int serverThreadPriority = 4;

    // debug
    public boolean showDebugMenu = false;
    public int benchmarkResets = 1000;
    public boolean useWatchdog = false;

    public final transient SeedQueueMultiKeyBinding[] keyBindings = new SeedQueueMultiKeyBinding[]{
            SeedQueueKeyBindings.play,
            SeedQueueKeyBindings.focusReset,
            SeedQueueKeyBindings.reset,
            SeedQueueKeyBindings.lock,
            SeedQueueKeyBindings.resetAll,
            SeedQueueKeyBindings.resetColumn,
            SeedQueueKeyBindings.resetRow,
            SeedQueueKeyBindings.playNextLock,
            SeedQueueKeyBindings.scheduleJoin,
            SeedQueueKeyBindings.scheduleAll,
            SeedQueueKeyBindings.startBenchmark,
            SeedQueueKeyBindings.cancelBenchmark
    };

    public boolean shouldUseWall() {
        return this.maxCapacity > 0 && this.useWall;
    }

    /**
     * Loads the config from disk, creating the file with default values if it does not exist yet.
     */
    public static SeedQueueConfig load() {
        SeedQueueConfig config = null;
        JsonObject keyBindings = null;
        if (FILE.exists()) {
            try (Reader reader = Files.newBufferedReader(FILE.toPath(), StandardCharsets.UTF_8)) {
                JsonObject jsonObject = new JsonParser().parse(reader).getAsJsonObject();
                config = GSON.fromJson(jsonObject, SeedQueueConfig.class);
                if (jsonObject.has("keyBindings")) {
                    keyBindings = jsonObject.getAsJsonObject("keyBindings");
                }
            } catch (IOException | RuntimeException e) {
                SeedQueue.LOGGER.error("Failed to load SeedQueue config, using default values!", e);
            }
        }
        if (config == null) {
            config = new SeedQueueConfig();
        }
        if (keyBindings != null) {
            for (SeedQueueMultiKeyBinding keyBinding : config.keyBindings) {
                try {
                    keyBinding.fromJson(keyBindings.get(keyBinding.getTranslationKey()));
                } catch (RuntimeException e) {
                    SeedQueue.LOGGER.warn("Failed to load key binding {}!", keyBinding.getTranslationKey(), e);
                }
            }
        }
        config.validate();
        config.save();
        return config;
    }

    public void save() {
        File dir = FILE.getParentFile();
        if (!dir.exists() && !dir.mkdirs()) {
            SeedQueue.LOGGER.warn("Failed to create config directory!");
            return;
        }
        JsonObject jsonObject = GSON.toJsonTree(this).getAsJsonObject();
        JsonObject keyBindings = new JsonObject();
        for (SeedQueueMultiKeyBinding keyBinding : this.keyBindings) {
            keyBindings.add(keyBinding.getTranslationKey(), keyBinding.toJson());
        }
        jsonObject.add("keyBindings", keyBindings);
        try (Writer writer = Files.newBufferedWriter(FILE.toPath(), StandardCharsets.UTF_8)) {
            GSON.toJson(jsonObject, writer);
        } catch (IOException e) {
            SeedQueue.LOGGER.error("Failed to save SeedQueue config!", e);
        }
    }

    /**
     * Same bounds as 1.8.9 SeedQueue's config annotations.
     */
    private void validate() {
        this.maxCapacity = clamp(this.maxCapacity, 0, 30);
        this.maxConcurrently = clamp(this.maxConcurrently, 0, 30);
        this.maxConcurrently_onWall = clamp(this.maxConcurrently_onWall, 1, 30);
        this.rows = clamp(this.rows, 1, 10);
        this.columns = clamp(this.columns, 1, 10);
        this.resetCooldown = clamp(this.resetCooldown, 0, 1000);
        this.wallFPS = clamp(this.wallFPS, 1, 255);
        this.preparingPreviews = clamp(this.preparingPreviews, -1, 30);
        this.seedQueueThreadPriority = clamp(this.seedQueueThreadPriority, Thread.MIN_PRIORITY, Thread.NORM_PRIORITY);
        this.serverThreadPriority = clamp(this.serverThreadPriority, Thread.MIN_PRIORITY, Thread.NORM_PRIORITY);
        this.benchmarkResets = clamp(this.benchmarkResets, 1, Integer.MAX_VALUE);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * @return This config as JSON, for logging (see SeedQueueSystemInfo).
     */
    public String toJsonString() {
        return GSON.toJson(GSON.toJsonTree(this));
    }
}
