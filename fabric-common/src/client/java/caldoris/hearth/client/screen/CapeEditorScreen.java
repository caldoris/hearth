package caldoris.hearth.client.screen;

import net.minecraft.client.gui.screens.Screen;

public final class CapeEditorScreen {
    private CapeEditorScreen() {
    }

    public static Screen open(Screen parent) {
        return new SkinEditorScreen(parent, true);
    }
}
