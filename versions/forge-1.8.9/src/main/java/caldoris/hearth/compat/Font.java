package caldoris.hearth.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

public final class Font {
    public static final Font INSTANCE = new Font();
    public final int lineHeight = 9;

    private Font() {
    }

    FontRenderer renderer() {
        return Minecraft.getMinecraft().fontRendererObj;
    }

    public int width(String text) {
        return renderer().getStringWidth(text);
    }

    public int width(Component component) {
        return renderer().getStringWidth(component.getString());
    }

    public String plainSubstrByWidth(String text, int maxWidth) {
        return renderer().trimStringToWidth(text, maxWidth);
    }

    public String plainSubstrByWidth(String text, int maxWidth, boolean fromEnd) {
        return renderer().trimStringToWidth(text, maxWidth, fromEnd);
    }
}
