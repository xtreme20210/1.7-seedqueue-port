package me.contaria.seedqueue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * SeedQueue config, stored as JSON in {@code config/seedqueue.json}.
 * <p>
 * The 1.16 version uses SpeedrunAPI for its config, which does not exist for 1.7.10.
 * Field names match the 1.16 config so existing documentation still applies.
 */
public class SeedQueueConfig {
    public static final int AUTO = 0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File FILE = new File("config", "seedqueue.json");

    // Queue
    public int maxCapacity = 0;
    public int maxConcurrently = 1;
    public int maxConcurrently_onWall = 4;
    public int maxWorldGenerationPercentage = 100;
    public boolean resumeOnFilledQueue = false;

    // Wall
    public boolean useWall = true;
    public int rows = 2;
    public int columns = 2;
    public int resetCooldown = 150;
    public boolean bypassWall = false;
    public boolean smartSwitch = false;
    public int preparingPreviews = -1; // auto
    public int wallFPS = 60;

    // Misc
    public boolean reduceLevelList = true;
    public int benchmarkResets = 1000;
    public boolean checkMinMemory = true;
    public boolean showDebugMenu = false;
    public boolean showChunkMaps = false;

    // Advanced
    public int seedQueueThreadPriority = Thread.NORM_PRIORITY;
    public int serverThreadPriority = 4;

    public boolean shouldUseWall() {
        return this.useWall && this.rows * this.columns > 0;
    }

    /**
     * Loads the config from disk, creating the file with default values if it does not exist yet.
     */
    public static SeedQueueConfig load() {
        SeedQueueConfig config = null;
        if (FILE.exists()) {
            try (Reader reader = Files.newBufferedReader(FILE.toPath(), StandardCharsets.UTF_8)) {
                config = GSON.fromJson(reader, SeedQueueConfig.class);
            } catch (IOException | JsonParseException e) {
                SeedQueue.LOGGER.error("Failed to load SeedQueue config, using default values!", e);
            }
        }
        if (config == null) {
            config = new SeedQueueConfig();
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
        try (Writer writer = Files.newBufferedWriter(FILE.toPath(), StandardCharsets.UTF_8)) {
            GSON.toJson(this, writer);
        } catch (IOException e) {
            SeedQueue.LOGGER.error("Failed to save SeedQueue config!", e);
        }
    }

    private void validate() {
        this.maxCapacity = clamp(this.maxCapacity, 0, 30);
        this.maxConcurrently = clamp(this.maxConcurrently, 0, 30);
        this.maxConcurrently_onWall = clamp(this.maxConcurrently_onWall, 0, 30);
        this.maxWorldGenerationPercentage = clamp(this.maxWorldGenerationPercentage, 0, 100);
        this.rows = clamp(this.rows, 1, 10);
        this.columns = clamp(this.columns, 1, 10);
        this.resetCooldown = clamp(this.resetCooldown, 0, 1000);
        this.preparingPreviews = clamp(this.preparingPreviews, -1, 30);
        this.wallFPS = clamp(this.wallFPS, 5, 255);
        this.benchmarkResets = clamp(this.benchmarkResets, 1, 100000);
        this.seedQueueThreadPriority = clamp(this.seedQueueThreadPriority, Thread.MIN_PRIORITY, Thread.MAX_PRIORITY);
        this.serverThreadPriority = clamp(this.serverThreadPriority, Thread.MIN_PRIORITY, Thread.MAX_PRIORITY);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
