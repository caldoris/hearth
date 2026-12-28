package caldoris.hearth.compat;

public class Button extends AbstractWidget {
    public interface OnPress {
        void onPress(Button button);
    }

    private final OnPress onPress;

    protected Button(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    public static Builder builder(Component message, OnPress onPress) {
        return new Builder(message, onPress);
    }

    public static final class Builder {
        private final Component message;
        private final OnPress onPress;
        private int x;
        private int y;
        private int width = 150;
        private int height = 20;
        private Tooltip tooltip;

        private Builder(Component message, OnPress onPress) {
            this.message = message;
            this.onPress = onPress;
        }

        public Builder bounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder pos(int x, int y) {
            this.x = x;
            this.y = y;
            return this;
        }

        public Builder width(int width) {
            this.width = width;
            return this;
        }

        public Builder tooltip(Tooltip tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        public Button build() {
            Button button = new Button(x, y, width, height, message, onPress);
            button.setTooltip(tooltip);
            return button;
        }
    }

    private static final net.minecraft.util.ResourceLocation WIDGETS = new net.minecraft.util.ResourceLocation("textures/gui/widgets.png");

    private static void piece(int x, int y, int w, int h, float u, float v, int uw, int vh) {
        if (w > 0 && h > 0 && uw > 0 && vh > 0) {
            net.minecraft.client.gui.Gui.drawScaledCustomSizeModalRect(x, y, u, v, uw, vh, w, h, 256.0F, 256.0F);
        }
    }

    static void drawSprite(int x, int y, int w, int h, int v) {
        int cx = Math.min(4, w / 2);
        int top = Math.min(3, h / 2);
        int bottom = Math.min(3, h - top);
        int mw = w - 2 * cx;
        int mh = h - top - bottom;
        int srcMidW = 200 - 2 * cx;
        int srcMidH = 20 - top - bottom;
        net.minecraft.client.renderer.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        net.minecraft.client.renderer.GlStateManager.enableBlend();
        net.minecraft.client.Minecraft.getMinecraft().getTextureManager().bindTexture(WIDGETS);
        piece(x, y, cx, top, 0, v, cx, top);
        piece(x + cx, y, mw, top, cx, v, srcMidW, top);
        piece(x + w - cx, y, cx, top, 200 - cx, v, cx, top);
        piece(x, y + top, cx, mh, 0, v + top, cx, srcMidH);
        piece(x + cx, y + top, mw, mh, cx, v + top, srcMidW, srcMidH);
        piece(x + w - cx, y + top, cx, mh, 200 - cx, v + top, cx, srcMidH);
        piece(x, y + h - bottom, cx, bottom, 0, v + 20 - bottom, cx, bottom);
        piece(x + cx, y + h - bottom, mw, bottom, cx, v + 20 - bottom, srcMidW, bottom);
        piece(x + w - cx, y + h - bottom, cx, bottom, 200 - cx, v + 20 - bottom, cx, bottom);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean hover = active && isMouseOver(mouseX, mouseY);
        int x = getX();
        int y = getY();
        drawSprite(x, y, width, height, !active ? 46 : (hover || isFocused()) ? 86 : 66);
        Font font = Font.INSTANCE;
        String label = getMessage().getString();
        int textWidth = font.width(label);
        if (textWidth > width - 6) {
            label = font.plainSubstrByWidth(label, width - 6);
            textWidth = font.width(label);
        }
        g.text(font, label, x + (width - textWidth) / 2, y + (height - 8) / 2, active ? 0xFFFFFFFF : 0xFFA0A0A0, true);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (active && visible && event.button() == 0 && isMouseOver(event.x(), event.y())) {
            if (onPress != null) {
                onPress.onPress(this);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (active && visible && isFocused() && (event.key() == 257 || event.key() == 32)) {
            if (onPress != null) {
                onPress.onPress(this);
            }
            return true;
        }
        return false;
    }
}
