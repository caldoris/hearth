package caldoris.hearth.client;

import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.EditBox;
import caldoris.hearth.compat.GuiEventListener;
import caldoris.hearth.compat.Screen;

public final class CursorHover {
    private CursorHover() {
    }

    public static boolean overButton(Screen screen, double mouseX, double mouseY) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof Button && ((Button) child).active && ((Button) child).visible && child.isMouseOver(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    public static boolean overTextBox(Screen screen, double mouseX, double mouseY) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof EditBox && ((EditBox) child).visible && child.isMouseOver(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    public static void apply(boolean hand, boolean typing) {
        GuiCursor.setIBeam(typing);
        GuiCursor.setHand(hand && !typing);
    }

    public static void update(Screen screen, double mouseX, double mouseY, boolean extraHand, boolean extraTyping) {
        apply(extraHand || overButton(screen, mouseX, mouseY), extraTyping || overTextBox(screen, mouseX, mouseY));
    }
}
