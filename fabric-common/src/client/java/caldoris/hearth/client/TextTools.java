package caldoris.hearth.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class TextTools {
    private TextTools() {
    }

    public static void drawScaled(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color, float scale, boolean shadow) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, shadow);
        g.pose().popMatrix();
    }

    public static int widthScaled(Font font, String text, float scale) {
        return (int) Math.ceil(font.width(text) * scale);
    }

    public static String fitScaled(Font font, String text, float scale, int maxWidth) {
        if (widthScaled(font, text, scale) <= maxWidth) {
            return text;
        }
        String shown = font.plainSubstrByWidth(text, Math.max(1, (int) (maxWidth / scale) - font.width("...")));
        return shown + "...";
    }
}
