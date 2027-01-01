package caldoris.hearth.client.screen;

import caldoris.hearth.compat.Screen;

public final class CapeEditorScreen {
    private CapeEditorScreen() {
    }

    public static Screen open(Screen parent) {
        return new SkinEditorScreen(parent, true);
    }
}
