package caldoris.hearth.client;

import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public final class GuiImages {
    public static final class Tex {
        private final net.minecraft.util.ResourceLocation id;
        private final int width;
        private final int height;

        Tex(net.minecraft.util.ResourceLocation id, int width, int height) {
            this.id = id;
            this.width = width;
            this.height = height;
        }

        public net.minecraft.util.ResourceLocation id() { return id; }

        public int width() { return width; }

        public int height() { return height; }
    }

    private static final String NAMESPACE = "hearth";
    private static int counter = 0;

    private GuiImages() {
    }

    public static byte[] scaledPng(byte[] imageBytes, int w, int h) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (source == null) {
            throw new IOException("Not a picture");
        }
        return scaledPng(source, w, h);
    }

    public static byte[] scaledPng(BufferedImage source, int w, int h) throws IOException {
        BufferedImage scaled = highQualityScale(source, Math.max(1, w), Math.max(1, h));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(scaled, "png", out);
        return out.toByteArray();
    }

    public static BufferedImage highQualityScale(BufferedImage source, int w, int h) {
        BufferedImage current = toArgb(source);
        while (current.getWidth() / 2 >= w && current.getHeight() / 2 >= h) {
            current = drawScaled(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        if (current.getWidth() != w || current.getHeight() != h) {
            current = drawScaled(current, w, h);
        }
        return current;
    }

    private static BufferedImage toArgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_ARGB) {
            return source;
        }
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static BufferedImage drawScaled(BufferedImage source, int w, int h) {
        BufferedImage scaled = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, w, h, null);
        g.dispose();
        return scaled;
    }

    public static double guiScale() {
        try {
            return Math.max(1.0, new net.minecraft.client.gui.ScaledResolution(net.minecraft.client.Minecraft.getMinecraft()).getScaleFactor());
        } catch (RuntimeException e) {
            return 1.0;
        }
    }

    public static int pixels(int guiUnits) {
        return Math.max(1, (int) Math.round(guiUnits * guiScale()));
    }

    private static Tex fromImage(BufferedImage image, int w, int h, int filter) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        net.minecraft.client.renderer.texture.DynamicTexture texture = new net.minecraft.client.renderer.texture.DynamicTexture(image);
        net.minecraft.util.ResourceLocation id = mc.getTextureManager().getDynamicTextureLocation("hearth_img_" + (counter++), texture);
        net.minecraft.client.renderer.GlStateManager.bindTexture(texture.getGlTextureId());
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, filter);
        org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, filter);
        return new Tex(id, w, h);
    }

    public static Tex register(byte[] png, int w, int h) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                return null;
            }
            return fromImage(image, w, h, org.lwjgl.opengl.GL11.GL_LINEAR);
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't make a texture from a picture: " + e);
            return null;
        }
    }

    public static Tex registerRaw(int[] argb, int w, int h) {
        try {
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, w, h, argb, 0, w);
            return fromImage(image, w, h, org.lwjgl.opengl.GL11.GL_NEAREST);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void release(Tex tex) {
        if (tex != null) {
            try {
                net.minecraft.client.Minecraft.getMinecraft().getTextureManager().deleteTexture(tex.id());
            } catch (RuntimeException ignored) {
            }
        }
    }

    public static boolean clipBegin(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        try {
            net.minecraft.client.gui.ScaledResolution res = new net.minecraft.client.gui.ScaledResolution(net.minecraft.client.Minecraft.getMinecraft());
            int f = res.getScaleFactor();
            org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            org.lwjgl.opengl.GL11.glScissor(x0 * f, (res.getScaledHeight() - y1) * f, Math.max(0, (x1 - x0) * f), Math.max(0, (y1 - y0) * f));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void clipEnd(GuiGraphicsExtractor graphics) {
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
    }

    public static boolean draw(GuiGraphicsExtractor graphics, Tex tex, int x, int y, int drawW, int drawH) {
        if (tex == null) {
            return false;
        }
        try {
            net.minecraft.client.Minecraft.getMinecraft().getTextureManager().bindTexture(tex.id());
            net.minecraft.client.renderer.GlStateManager.enableBlend();
            net.minecraft.client.renderer.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            net.minecraft.client.gui.Gui.drawScaledCustomSizeModalRect(x, y, 0.0F, 0.0F, tex.width(), tex.height(), drawW, drawH, tex.width(), tex.height());
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
