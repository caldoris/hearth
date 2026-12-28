package caldoris.hearth.compat;

import net.minecraft.client.gui.GuiScreen;

public final class RealScreen extends Screen {
    private final GuiScreen real;

    public RealScreen(GuiScreen real) {
        super(Component.empty());
        this.real = real;
    }

    public GuiScreen real() {
        return real;
    }
}
