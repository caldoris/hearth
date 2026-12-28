package caldoris.hearth.compat;

public final class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();

    public final Font font = Font.INSTANCE;

    private Minecraft() {
    }

    public static Minecraft getInstance() {
        return INSTANCE;
    }

    private static net.minecraft.client.Minecraft real() {
        return net.minecraft.client.Minecraft.getMinecraft();
    }

    public void execute(Runnable task) {
        real().addScheduledTask(task);
    }

    public void setScreen(Screen screen) {
        real().displayGuiScreen(screen instanceof RealScreen ? ((RealScreen) screen).real() : screen);
    }

    public void setScreenAndShow(Screen screen) {
        setScreen(screen);
    }

    public java.io.File gameDirectory() {
        return real().mcDataDir;
    }

    public final KeyboardHandler keyboardHandler = new KeyboardHandler();

    public static final class KeyboardHandler {
        public String getClipboard() {
            String text = net.minecraft.client.gui.GuiScreen.getClipboardString();
            return text == null ? "" : text;
        }

        public void setClipboard(String text) {
            net.minecraft.client.gui.GuiScreen.setClipboardString(text);
        }
    }

    public Screen screen() {
        net.minecraft.client.gui.GuiScreen current = real().currentScreen;
        return current instanceof Screen ? (Screen) current : null;
    }

    public net.minecraft.client.Minecraft game() {
        return real();
    }
}
