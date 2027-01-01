package caldoris.hearth.client;

import caldoris.hearth.cape.CapeRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CapeDraw {
    private static final class Loaded {
        private final BufferedImage image;
        private final GuiImages.Tex tex;

        private Loaded(BufferedImage image, GuiImages.Tex tex) {
            this.image = image;
            this.tex = tex;
        }
    }

    private static final Map<String, Loaded> CACHE = new LinkedHashMap<>(32, 0.75F, true);

    public static final boolean ELYTRA = true;

    private CapeDraw() {
    }

    public static void draw(GuiGraphicsExtractor g, byte[] skinPng, byte[] capePng, boolean elytra, boolean slim,
                            double yaw, int x, int y, int w, int h) {
        shade = true;
        draw(g, skinPng, capePng, elytra, slim, yaw, x, (int) Math.round(y + h * 0.027), w, h, Math.min(h * 0.43 * 0.9375 / 16.0, w / 20.0));
        shade = false;
    }

    private static boolean shade;

    public static void draw(GuiGraphicsExtractor g, byte[] skinPng, byte[] capePng, boolean elytra, boolean slim,
                            double yaw, int x, int y, int w, int h, double scale) {
        if (elytra && capePng == null) {
            capePng = defaultElytra();
        }
        Loaded skin = load(skinPng, false);
        Loaded cape = load(capePng, false);
        Loaded flipped = elytra ? load(capePng, true) : null;
        for (CapeRender.Quad quad : CapeRender.quads(skin == null ? null : skin.image, cape == null ? null : cape.image,
                elytra, slim, yaw, scale, x + w / 2.0, y + h / 2.0)) {
            Loaded source = quad.texture == CapeRender.SKIN ? skin : quad.texture == CapeRender.CAPE ? cape : flipped;
            if (source == null || source.tex == null) {
                continue;
            }
            g.pose().pushMatrix();
            g.pose().mul(new Matrix3x2f(quad.ax / quad.width, quad.ay / quad.width, quad.bx / quad.height,
                    quad.by / quad.height, quad.x, quad.y));
            GuiImages.drawRegion(g, source.tex, quad.u, quad.v, quad.width, quad.height);
            g.pose().popMatrix();
        }
    }

    private static Loaded load(byte[] png, boolean flip) {
        if (png == null) {
            return null;
        }
        String key = Arrays.hashCode(png) + " " + png.length + " " + flip + " " + shade;
        Loaded loaded = CACHE.get(key);
        if (loaded != null) {
            return loaded;
        }
        BufferedImage image = CapeRender.read(png);
        if (image == null) {
            return null;
        }
        if (flip) {
            image = CapeRender.flip(image);
        }
        int width = image.getWidth();
        int height = image.getHeight();
        if (shade) {
            BufferedImage darker = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int argb = image.getRGB(x, y);
                    int red = ((argb >> 16) & 255) * 82 / 100;
                    int green = ((argb >> 8) & 255) * 82 / 100;
                    int blue = (argb & 255) * 82 / 100;
                    darker.setRGB(x, y, (argb & 0xFF000000) | (red << 16) | (green << 8) | blue);
                }
            }
            image = darker;
        }
        loaded = new Loaded(image, GuiImages.registerRaw(image.getRGB(0, 0, width, height, null, 0, width), width, height));
        CACHE.put(key, loaded);
        Iterator<Loaded> oldest = CACHE.values().iterator();
        while (CACHE.size() > 64) {
            GuiImages.release(oldest.next().tex);
            oldest.remove();
        }
        return loaded;
    }

    private static byte[] plain;
    private static int[] item;

    private static byte[] resource(String path) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(Identifier.fromNamespaceAndPath("minecraft", path))) {
            BufferedImage image = ImageIO.read(in);
            return image == null ? null : png(image);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] defaultElytra() {
        if (plain == null) {
            plain = resource("textures/entity/equipment/wings/elytra.png");
        }
        return plain != null ? plain : png(CapeRender.plainElytra());
    }

    public static int[] elytraIcon() {
        if (item == null) {
            byte[] bytes = resource("textures/item/elytra.png");
            BufferedImage image = bytes == null ? null : CapeRender.read(bytes);
            if (image != null) {
                item = image.getRGB(0, 0, 16, 16, null, 0, 16);
            }
        }
        return item;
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
