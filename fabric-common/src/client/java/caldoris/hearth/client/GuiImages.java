package caldoris.hearth.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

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
    public record Tex(Identifier id, int width, int height) {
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
            return Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale());
        } catch (RuntimeException e) {
            return 1.0;
        }
    }

    public static int pixels(int guiUnits) {
        return Math.max(1, (int) Math.round(guiUnits * guiScale()));
    }

    public static Tex register(byte[] png, int w, int h) {
        try {
            NativeImage image = NativeImage.read(NativeImage.Format.RGBA, new ByteArrayInputStream(png));
            String name = "img/" + (counter++);
            DynamicTexture texture = new DynamicTexture(() -> "Hearth picture " + name, image);
            smooth(texture);
            Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            return new Tex(id, w, h);
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't make a texture from a picture: " + e);
            return null;
        }
    }

    private static void smooth(Object texture) {
        try {
            for (Method m : texture.getClass().getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("setFilter") && p.length == 2 && p[0] == boolean.class && p[1] == boolean.class) {
                    m.invoke(texture, true, false);
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static boolean rawLooked;
    private static java.lang.reflect.Constructor<?> rawConstructor;
    private static java.lang.invoke.MethodHandle rawSetter;
    private static boolean rawAbgr;

    private static synchronized void lookUpRaw() {
        if (rawLooked) {
            return;
        }
        rawLooked = true;
        try {
            rawConstructor = NativeImage.class.getConstructor(NativeImage.Format.class, int.class, int.class, boolean.class);
            java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.lookup();
            for (Method m : NativeImage.class.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[0] == int.class && p[1] == int.class && p[2] == int.class) {
                    if (m.getName().equals("setPixelABGR")) {
                        rawSetter = lookup.unreflect(m);
                        rawAbgr = true;
                        break;
                    }
                    if (m.getName().equals("setPixel") && rawSetter == null) {
                        rawSetter = lookup.unreflect(m);
                        rawAbgr = false;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            rawSetter = null;
        }
    }

    public static Tex registerRaw(int[] argb, int w, int h) {
        lookUpRaw();
        if (rawConstructor == null || rawSetter == null) {
            return null;
        }
        try {
            NativeImage image = (NativeImage) rawConstructor.newInstance(NativeImage.Format.RGBA, w, h, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int c = argb[y * w + x];
                    int value = rawAbgr ? (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF) : c;
                    rawSetter.invoke(image, x, y, value);
                }
            }
            String name = "img/" + (counter++);
            DynamicTexture texture = new DynamicTexture(() -> "Hearth picture " + name, image);
            Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            return new Tex(id, w, h);
        } catch (Throwable t) {
            rawSetter = null;
            return null;
        }
    }

    public static void release(Tex tex) {
        if (tex != null) {
            try {
                Minecraft.getInstance().getTextureManager().release(tex.id());
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static boolean lookedUp;
    private static Method blit10;
    private static Method blit12;
    private static Object pipeline;

    private static synchronized void lookUp(GuiGraphicsExtractor graphics) {
        if (lookedUp) {
            return;
        }
        lookedUp = true;
        try {
            for (Method m : graphics.getClass().getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (Modifier.isStatic(m.getModifiers()) || p.length < 10 || p[1] != Identifier.class
                        || p[2] != int.class || p[3] != int.class || p[4] != float.class || p[5] != float.class) {
                    continue;
                }
                boolean allInts = true;
                for (int i = 6; i < p.length; i++) {
                    allInts &= p[i] == int.class;
                }
                if (!allInts) {
                    continue;
                }
                if (p.length == 10 && blit10 == null) {
                    blit10 = m;
                } else if (p.length == 12 && blit12 == null) {
                    blit12 = m;
                }
            }
            Method any = blit12 != null ? blit12 : blit10;
            if (any != null) {
                pipeline = findPipeline(any.getParameterTypes()[0]);
            }
        } catch (Throwable t) {
            System.err.println("[Hearth] Couldn't set up picture drawing: " + t);
        }
        if (pipeline == null || (blit10 == null && blit12 == null)) {
            System.err.println("[Hearth] Couldn't find the texture-drawing method; pictures show as gray boxes.");
            blit10 = null;
            blit12 = null;
        }
    }

    private static boolean clipLooked;
    private static Method clipOn;
    private static Method clipOff;

    private static synchronized void lookUpClip(GuiGraphicsExtractor graphics) {
        if (clipLooked) {
            return;
        }
        clipLooked = true;
        for (Method m : graphics.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getName().equals("enableScissor") && p.length == 4 && p[0] == int.class && p[1] == int.class
                    && p[2] == int.class && p[3] == int.class) {
                clipOn = m;
            } else if (m.getName().equals("disableScissor") && p.length == 0) {
                clipOff = m;
            }
        }
    }

    public static boolean clipBegin(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        lookUpClip(graphics);
        if (clipOn == null || clipOff == null) {
            return false;
        }
        try {
            clipOn.invoke(graphics, x0, y0, x1, y1);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            clipOn = null;
            return false;
        }
    }

    public static void clipEnd(GuiGraphicsExtractor graphics) {
        try {
            clipOff.invoke(graphics);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static Object findPipeline(Class<?> pipelineType) {
        for (String className : new String[]{"net.minecraft.client.renderer.RenderPipelines",
                "com.mojang.blaze3d.pipeline.RenderPipelines"}) {
            try {
                Class<?> holder = Class.forName(className);
                for (Field f : holder.getFields()) {
                    if (Modifier.isStatic(f.getModifiers()) && f.getName().equals("GUI_TEXTURED")
                            && pipelineType.isAssignableFrom(f.getType())) {
                        return f.get(null);
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        return null;
    }

    public static boolean draw(GuiGraphicsExtractor graphics, Tex tex, int x, int y, int drawW, int drawH) {
        if (tex == null) {
            return false;
        }
        lookUp(graphics);
        try {
            if (blit12 != null) {
                blit12.invoke(graphics, pipeline, tex.id(), x, y, 0f, 0f, drawW, drawH,
                        tex.width(), tex.height(), tex.width(), tex.height());
                return true;
            }
            if (blit10 != null && tex.width() == drawW && tex.height() == drawH) {
                blit10.invoke(graphics, pipeline, tex.id(), x, y, 0f, 0f, drawW, drawH,
                        tex.width(), tex.height());
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't draw a picture: " + e);
            blit10 = null;
            blit12 = null;
        }
        return false;
    }
}
