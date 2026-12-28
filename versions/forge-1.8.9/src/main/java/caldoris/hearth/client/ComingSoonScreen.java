package caldoris.hearth.client;

import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.Component;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.Screen;

public class ComingSoonScreen extends Screen {
    private final Screen parent;
    private final String what;

    public ComingSoonScreen(Screen parent, String what) {
        super(Component.literal(what));
        this.parent = parent;
        this.what = what;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(width / 2 - 50, height / 2 + 12, 100, 20).build());
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xCC000000);
        String a = what + " isn't available on Minecraft 1.8.9 yet.";
        g.text(font, a, (width - font.width(a)) / 2, height / 2 - 12, 0xFFFFFFFF, true);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }
}
