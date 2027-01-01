package caldoris.hearth.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;

public final class HomeStyle {
    public static final int PANEL = 0xF4141619;
    public static final int PANEL_EDGE = 0x28FFFFFF;
    public static final int ROW = 0x10FFFFFF;
    public static final int HOVER = 0x22FFFFFF;
    public static final int ACCENT = 0xFF3F9595;
    public static final int ACCENT_SOFT = 0xD01A5252;
    public static final int FILL = 0xFF1F5C5C;
    public static final int DIVIDER = 0x443F9595;
    public static final int DANGER = 0x80D9534F;
    public static final int TEXT = 0xFFDCE0E4;
    public static final int SOFT_TEXT = 0xFFC4C8CE;
    public static final int MUTED = 0xFF7C828B;
    public static final int DISABLED = 0xFF6F757D;
    public static final int TRACK_OFF = 0xFF3A4046;
    public static final int KNOB = 0xFFD5DADF;

    private HomeStyle() {
    }

    public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        boolean smooth = r >= 6;
        for (int i = 0; i < r; i++) {
            double d = r - i - 0.5;
            double inset = r - Math.sqrt(Math.max(0.0, (double) r * r - d * d));
            int in = smooth ? (int) Math.ceil(inset) : (int) Math.round(inset);
            if (in < w - in) {
                g.fill(x + in, y + i, x + w - in, y + i + 1, color);
                g.fill(x + in, y + h - 1 - i, x + w - in, y + h - i, color);
            }
            if (smooth && in > inset && in - 1 >= 0) {
                int alpha = (int) Math.round((color >>> 24) * (in - inset));
                int soft = (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0xFFFFFF);
                int e = in - 1;
                g.fill(x + e, y + i, x + e + 1, y + i + 1, soft);
                g.fill(x + w - e - 1, y + i, x + w - e, y + i + 1, soft);
                g.fill(x + e, y + h - 1 - i, x + e + 1, y + h - i, soft);
                g.fill(x + w - e - 1, y + h - 1 - i, x + w - e, y + h - i, soft);
            }
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }

    public static void glass(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        round(g, x, y, w, h, 9, PANEL_EDGE);
        round(g, x + 1, y + 1, w - 2, h - 2, 8, PANEL);
    }

    public static void field(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean focused) {
        round(g, x, y, w, h, 3, focused ? 0x66000000 : 0x4A000000);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, focused ? ACCENT : 0x26FFFFFF);
    }

    public static Renderable field(EditBox box) {
        final int x = box.getX();
        final int y = box.getY();
        final int w = box.getWidth();
        final int h = box.getHeight();
        box.setBordered(false);
        box.setX(x + 5);
        box.setY(y + (h - 8) / 2);
        box.setWidth(w - 10);
        box.setHeight(h - (h - 8) / 2);
        return (g, mouseX, mouseY, partialTick) -> {
            field(g, x, y, w, h, box.isFocused());
        };
    }

    public static void button(GuiGraphicsExtractor g, Font font, Button button, int mouseX, int mouseY) {
        int x = button.getX();
        int y = button.getY();
        int w = button.getWidth();
        int h = button.getHeight();
        boolean hovered = button.active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        round(g, x, y, w, h, 3, hovered ? HOVER : ROW);
        String label = font.plainSubstrByWidth(button.getMessage().getString(), w - 8);
        g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, button.active ? TEXT : DISABLED, false);
    }

    public static void tip(GuiGraphicsExtractor g, Font font, String title, String text, int mouseX, int mouseY, int screenW,
                           int screenH) {
        int maxW = Math.max(60, Math.min(200, screenW - 30));
        java.util.List<String> lines = new java.util.ArrayList<>();
        String line = "";
        for (String word : (text == null ? title : title + " \n" + text).split(" ")) {
            String joined = line.isEmpty() ? word : line + " " + word;
            if (word.startsWith("\n") || (!line.isEmpty() && font.width(joined) > maxW)) {
                lines.add(line);
                line = word.replace("\n", "");
            } else {
                line = joined;
            }
        }
        lines.add(line);
        int titleLines = 1;
        if (text == null) {
            titleLines = lines.size();
        }
        int w = 0;
        for (String each : lines) {
            w = Math.max(w, font.width(each));
        }
        int h = 2 + lines.size() * 10;
        int x = mouseX + 12 + w + 6 > screenW ? Math.max(6, mouseX - w - 18) : mouseX + 12;
        int y = Math.max(6, Math.min(mouseY - 12, screenH - h - 6));
        glass(g, x - 5, y - 5, w + 10, h + 6);
        for (int i = 0; i < lines.size(); i++) {
            g.text(font, lines.get(i), x, y + i * 10 + (i >= titleLines ? 2 : 0), i < titleLines ? ACCENT : SOFT_TEXT, false);
        }
    }
}
