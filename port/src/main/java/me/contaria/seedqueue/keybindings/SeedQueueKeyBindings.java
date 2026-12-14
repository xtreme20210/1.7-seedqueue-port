package me.contaria.seedqueue.keybindings;

import net.minecraft.client.option.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Wall Screen key bindings.
 * <p>
 * Unlike 1.16 SeedQueue, which has its own key bindings screen, these are vanilla key bindings in their own
 * "SeedQueue Wall" category of the Controls screen. Like every vanilla key binding they can be bound to a key or a
 * mouse button (stored as {@code button - 100}). Secondary and blocking keys are not supported.
 */
public final class SeedQueueKeyBindings {
    public static final String CATEGORY = "seedqueue.key.category";

    public static final KeyBinding play = create("play", Keyboard.KEY_R);
    public static final KeyBinding lock = create("lock", Keyboard.KEY_L);
    public static final KeyBinding reset = create("reset", Keyboard.KEY_E);
    public static final KeyBinding resetAll = create("resetAll", Keyboard.KEY_T);
    public static final KeyBinding focusReset = create("focusReset", Keyboard.KEY_F);
    public static final KeyBinding resetColumn = create("resetColumn", Keyboard.KEY_NONE);
    public static final KeyBinding resetRow = create("resetRow", Keyboard.KEY_NONE);
    public static final KeyBinding playNextLock = create("playNextLock", Keyboard.KEY_NONE);
    public static final KeyBinding resetLastLock = create("resetLastLock", Keyboard.KEY_NONE);
    public static final KeyBinding scheduleJoin = create("scheduleJoin", Keyboard.KEY_NONE);
    public static final KeyBinding scheduleAll = create("scheduleAll", Keyboard.KEY_NONE);
    public static final KeyBinding startBenchmark = create("startBenchmark", Keyboard.KEY_NONE);
    public static final KeyBinding cancelBenchmark = create("cancelBenchmark", Keyboard.KEY_NONE);
    public static final KeyBinding quitWall = create("quitWall", Keyboard.KEY_ESCAPE);

    private static List<KeyBinding> all;

    private SeedQueueKeyBindings() {
    }

    private static KeyBinding create(String name, int defaultCode) {
        KeyBinding keyBinding = new KeyBinding("seedqueue.key." + name, defaultCode, CATEGORY);
        if (all == null) {
            all = new ArrayList<>();
        }
        all.add(keyBinding);
        return keyBinding;
    }

    /**
     * Appends the Wall key bindings to the given array (once), so they are loaded, saved and shown in the Controls screen.
     */
    public static KeyBinding[] register(KeyBinding[] allKeys) {
        List<KeyBinding> keys = new ArrayList<>(Arrays.asList(allKeys));
        for (KeyBinding keyBinding : all) {
            if (!keys.contains(keyBinding)) {
                keys.add(keyBinding);
            }
        }
        return keys.toArray(new KeyBinding[0]);
    }

    /**
     * @param keyCode An LWJGL keyboard key code.
     */
    public static boolean matchesKey(KeyBinding keyBinding, int keyCode) {
        return keyCode != Keyboard.KEY_NONE && keyBinding.getCode() == keyCode;
    }

    /**
     * @param button An LWJGL mouse button, vanilla stores mouse buttons as {@code button - 100}.
     */
    public static boolean matchesMouse(KeyBinding keyBinding, int button) {
        return keyBinding.getCode() == button - 100;
    }
}
