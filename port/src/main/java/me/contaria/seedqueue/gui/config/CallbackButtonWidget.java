package me.contaria.seedqueue.gui.config;

import net.minecraft.client.gui.widget.ButtonWidget;

import java.util.function.Consumer;

/**
 * Stands in for SpeedrunAPI's CallbackButtonWidget, which 1.8.9 SeedQueue uses (SpeedrunAPI has no 1.7.10 version).
 */
public class CallbackButtonWidget extends ButtonWidget implements ButtonWidgetCallback {
    private final Consumer<ButtonWidget> onPress;

    public CallbackButtonWidget(int x, int y, int width, int height, String message, Consumer<ButtonWidget> onPress) {
        super(-1, x, y, width, height, message);
        this.onPress = onPress;
    }

    @Override
    public void onPress() {
        this.onPress.accept(this);
    }
}
