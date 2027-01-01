package caldoris.hearth.client;

import caldoris.hearth.cape.CapeRender;
import caldoris.hearth.compat.GuiGraphicsExtractor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CapeDraw {
    private static final Map<String, GuiImages.Tex> CACHE = new LinkedHashMap<String, GuiImages.Tex>(64, 0.75F, true);

    public static final boolean ELYTRA = false;

    private CapeDraw() {
    }

    public static void draw(GuiGraphicsExtractor g, byte[] skinPng, byte[] capePng, boolean elytra, boolean slim,
                            double yaw, int x, int y, int w, int h) {
        draw(g, skinPng, capePng, elytra, slim, yaw, x, (int) (y - h * 0.04), w, h, Math.min(h * 0.43 * 0.9375 / 16.0, w / 20.0));
    }

    public static void draw(GuiGraphicsExtractor g, byte[] skinPng, byte[] capePng, boolean elytra, boolean slim,
                            double yaw, int x, int y, int w, int h, double scale) {
        if (elytra && capePng == null) {
            capePng = png(CapeRender.plainElytra());
        }
        double turn = Math.round(yaw * 32) / 32.0;
        int wide = GuiImages.pixels(w);
        int tall = GuiImages.pixels(h);
        String key = Arrays.hashCode(skinPng) + " " + Arrays.hashCode(capePng) + " " + elytra + " " + slim + " " + turn
                + " " + wide + " " + tall + " " + scale;
        GuiImages.Tex tex = CACHE.get(key);
        if (tex == null) {
            BufferedImage skin = CapeRender.read(skinPng);
            BufferedImage cape = CapeRender.read(capePng);
            int[] picture = CapeRender.paint(CapeRender.quads(skin, cape, elytra, slim, turn, scale * wide / w, wide / 2.0,
                    tall / 2.0), skin, cape, wide, tall);
            tex = GuiImages.registerRaw(picture, wide, tall);
            CACHE.put(key, tex);
            Iterator<GuiImages.Tex> oldest = CACHE.values().iterator();
            while (CACHE.size() > 160) {
                GuiImages.release(oldest.next());
                oldest.remove();
            }
        }
        GuiImages.draw(g, tex, x, y, w, h);
    }

    public static int[] elytraIcon() {
        return null;
    }

    public static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
