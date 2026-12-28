package caldoris.hearth.client;

import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

public final class ChatTabClicks implements GuiEventListener {
    private final ChatTabBar bar;
    private final Screen screen;

    public ChatTabClicks(ChatTabBar bar, Screen screen) {
        this.bar = bar;
        this.screen = screen;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return bar.indexAt(mouseX, mouseY) >= 0;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            int index = bar.indexAt(event.x(), event.y());
            if (index >= 0) {
                bar.activate(index, screen);
            }
        }
        return false;
    }

    @Override
    public void setFocused(boolean focused) {
    }

    @Override
    public boolean isFocused() {
        return false;
    }
}
