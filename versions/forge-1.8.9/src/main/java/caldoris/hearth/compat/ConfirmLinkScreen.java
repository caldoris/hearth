package caldoris.hearth.compat;

import java.net.URI;

public final class ConfirmLinkScreen extends Screen {
    private final Screen parent;
    private final URI uri;

    private ConfirmLinkScreen(Screen parent, URI uri) {
        super(Component.literal("Open this link?"));
        this.parent = parent;
        this.uri = uri;
    }

    public static void confirmLinkNow(Screen parent, URI uri) {
        Minecraft.getInstance().setScreen(new ConfirmLinkScreen(parent, uri));
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int by = height / 2 + 20;
        addRenderableWidget(Button.builder(Component.literal("Open"), b -> {
            try {
                java.awt.Desktop.getDesktop().browse(uri);
            } catch (Exception | Error e) {
                System.err.println("[Hearth] Couldn't open the link: " + e);
            }
            onClose();
        }).bounds(cx - 105, by, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx + 5, by, 100, 20).build());
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xB0000000);
        String question = "Open this link in your browser?";
        g.text(font, question, (width - font.width(question)) / 2, height / 2 - 24, 0xFFFFFFFF, true);
        String url = font.plainSubstrByWidth(uri.toString(), width - 40);
        g.text(font, url, (width - font.width(url)) / 2, height / 2 - 8, 0xFFAAAAAA, true);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }
}
