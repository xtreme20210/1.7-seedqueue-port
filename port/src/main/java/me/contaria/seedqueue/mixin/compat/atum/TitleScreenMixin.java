package me.contaria.seedqueue.mixin.compat.atum;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueEntry;
import me.contaria.seedqueue.SeedQueueThread;
import me.contaria.seedqueue.gui.wall.SeedQueueWallScreen;
import me.contaria.seedqueue.sounds.SeedQueueSounds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * 1.7.10 Atum resets by opening the title screen. Its {@code TitleScreen#init} handler then opens a
 * {@code CreateWorldScreen} which creates the next world. When SeedQueue is active, this opens the Wall Screen
 * or loads the next queued world instead (the 1.8.9 equivalent is {@code AtumMixin#openSeedQueueWallScreen} on Atum#createNewWorld).
 */
@Mixin(value = TitleScreen.class, priority = 1500)
public abstract class TitleScreenMixin {

    @Dynamic
    @TargetHandler(
            mixin = "me.voidxwalker.autoreset.mixin.TitleScreenMixin",
            name = "init"
    )
    @WrapOperation(
            method = "@MixinSquared:Handler",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;setScreen(Lnet/minecraft/client/gui/screen/Screen;)V"
            )
    )
    private void openSeedQueueWallScreen(MinecraftClient client, Screen screen, Operation<Void> original) {
        if (!SeedQueue.isActive()) {
            SeedQueue.start();
        }
        if (!SeedQueue.isActive()) {
            original.call(client, screen);
            return;
        }
        if (SeedQueue.config.shouldUseWall()) {
            if (SeedQueue.config.bypassWall) {
                Optional<SeedQueueEntry> nextSeedQueueEntry = SeedQueue.getEntryMatching(entry -> entry.isReady() && entry.isLocked());
                if (nextSeedQueueEntry.isPresent()) {
                    SeedQueueSounds.play(SeedQueueSounds.BYPASS_WALL);
                    SeedQueue.playEntry(nextSeedQueueEntry.get());
                    return;
                }
            }
            SeedQueueSounds.play(SeedQueueSounds.OPEN_WALL);
            original.call(client, new SeedQueueWallScreen());
            return;
        }
        if (!SeedQueue.playEntry()) {
            // the queue is empty, create a world normally
            // Atum's world creation is not thread safe (attempt counters, config file), so don't run it alongside the SeedQueue thread
            synchronized (SeedQueueThread.WORLD_CREATION_LOCK) {
                original.call(client, screen);
            }
        }
    }
}
