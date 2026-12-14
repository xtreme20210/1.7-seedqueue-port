package me.contaria.seedqueue.debug;

import com.sun.management.OperatingSystemMXBean;
import me.contaria.seedqueue.SeedQueue;
import org.lwjgl.opengl.GL11;

import java.lang.management.ManagementFactory;

/**
 * Ported from 1.8.9 SeedQueue.
 * 1.7.10: the CPU name is not logged, 1.8.9 gets it from oshi, which 1.7.10 does not bundle.
 */
public class SeedQueueSystemInfo {

    public static void logSystemInformation() {
        if (Boolean.parseBoolean(System.getProperty("seedqueue.logSystemInfo", "true"))) {
            SeedQueue.LOGGER.info("System Information (Logged by SeedQueue):");
            SeedQueue.LOGGER.info("Operating System: {}", System.getProperty("os.name"));
            SeedQueue.LOGGER.info("OS Version: {}", System.getProperty("os.version"));
            SeedQueue.LOGGER.info("GPU: {}", getGpuInfo());
            SeedQueue.LOGGER.info("Java Version: {}", System.getProperty("java.version"));
            SeedQueue.LOGGER.info("JVM Arguments: {}", getJavaArguments());
            SeedQueue.LOGGER.info("Total Physical Memory (MB): {}", getTotalPhysicalMemory());
            SeedQueue.LOGGER.info("Max Memory (MB): {}", getMaxAllocatedMemory());
            SeedQueue.LOGGER.info("Total Processors: {}", getTotalPhysicalProcessors());
            SeedQueue.LOGGER.info("Available Processors: {}", getAvailableProcessors());
        }
    }

    private static String getGpuInfo() {
        return GL11.glGetString(GL11.GL_RENDERER);
    }

    private static String getJavaArguments() {
        return String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments());
    }

    private static long getTotalPhysicalMemory() {
        try {
            return ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class).getTotalPhysicalMemorySize() / (1024 * 1024);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static long getMaxAllocatedMemory() {
        return Runtime.getRuntime().maxMemory() / (1024 * 1024);
    }

    private static int getTotalPhysicalProcessors() {
        return ManagementFactory.getOperatingSystemMXBean().getAvailableProcessors();
    }

    private static int getAvailableProcessors() {
        return Runtime.getRuntime().availableProcessors();
    }

    public static void logConfigSettings() {
        if (Boolean.parseBoolean(System.getProperty("seedqueue.logConfigSettings", "true"))) {
            SeedQueue.LOGGER.info("SeedQueue Config settings: {}", SeedQueue.config.toJsonString());
        }
    }
}
