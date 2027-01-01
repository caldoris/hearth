package caldoris.hearth.skin;

import caldoris.hearth.client.GuiImages;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.skin.editor.ModelRaster;
import caldoris.hearth.skin.editor.SkinDoc;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SkinModelRenderer {
    private static final int MAX_PICTURES = 128;
    private static final int SUPERSAMPLE = 2;
    private static final int MAX_DOCS = 16;

    private static final Map<String, GuiImages.Tex> PICTURES = new LinkedHashMap<String, GuiImages.Tex>(64, 0.75F, true);
    private static final Map<String, SkinDoc> DOCS = new HashMap<String, SkinDoc>();

    private SkinModelRenderer() {
    }

    public static synchronized void releaseAll() {
        for (GuiImages.Tex tex : PICTURES.values()) {
            GuiImages.release(tex);
        }
        PICTURES.clear();
        DOCS.clear();
    }

    public static boolean drawElytra(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                                     int x0, int y0, int x1, int y1, float bodyRotationDegrees, int lightLevel) {
        return false;
    }

    public static boolean draw(GuiGraphicsExtractor graphics, byte[] png, boolean slim, int x0, int y0, int x1, int y1,
                               float bodyRotationDegrees, int lightLevel) {
        return draw(graphics, png, slim, null, x0, y0, x1, y1, bodyRotationDegrees, lightLevel);
    }

    private static int glFailures;

    public static synchronized boolean draw(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                                            int x0, int y0, int x1, int y1, float bodyRotationDegrees, int lightLevel) {
        if (png == null) {
            return false;
        }
        if (glFailures < 3) {
            try {
                if (drawModel(graphics, png, slim, capePng, x0, y0, x1, y1, bodyRotationDegrees)) {
                    return true;
                }
            } catch (RuntimeException | LinkageError e) {
                glFailures++;
                System.err.println("[Hearth] The 3D skin model couldn't be drawn directly (" + e + "); using the picture version.");
            }
        }
        return drawSoftware(graphics, png, slim, capePng, x0, y0, x1, y1, bodyRotationDegrees);
    }

    private static final Map<String, net.minecraft.util.ResourceLocation> TEXTURES = new LinkedHashMap<String, net.minecraft.util.ResourceLocation>();
    private static net.minecraft.client.model.ModelPlayer wideModel;
    private static net.minecraft.client.model.ModelPlayer slimModel;
    private static int textureCounter;

    private static net.minecraft.util.ResourceLocation textureFrom(String key, BufferedImage image) {
        net.minecraft.util.ResourceLocation known = TEXTURES.get(key);
        if (known != null) {
            return known;
        }
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        net.minecraft.client.renderer.texture.DynamicTexture texture = new net.minecraft.client.renderer.texture.DynamicTexture(image);
        net.minecraft.util.ResourceLocation id = mc.getTextureManager().getDynamicTextureLocation("hearth_skin_" + (textureCounter++), texture);
        TEXTURES.put(key, id);
        while (TEXTURES.size() > 40) {
            Iterator<Map.Entry<String, net.minecraft.util.ResourceLocation>> it = TEXTURES.entrySet().iterator();
            net.minecraft.util.ResourceLocation eldest = it.next().getValue();
            it.remove();
            mc.getTextureManager().deleteTexture(eldest);
        }
        return id;
    }

    private static net.minecraft.util.ResourceLocation skinTexture(String skinKey, byte[] png, boolean slim) throws IOException {
        net.minecraft.util.ResourceLocation known = TEXTURES.get("skin:" + skinKey);
        if (known != null) {
            return known;
        }
        SkinDoc doc = SkinDoc.fromPng(png, "preview", slim);
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 64, 64, doc.pixels, 0, 64);
        return textureFrom("skin:" + skinKey, image);
    }

    private static net.minecraft.util.ResourceLocation capeTexture(byte[] capePng) throws IOException {
        String key = "cape:" + capePng.length + ":" + Arrays.hashCode(capePng);
        net.minecraft.util.ResourceLocation known = TEXTURES.get(key);
        if (known != null) {
            return known;
        }
        SkinDoc holder = SkinDoc.blank("cape", false);
        holder.setCapePng(capePng);
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 64, 32, holder.capePixels, 0, 64);
        return textureFrom(key, image);
    }

    private static boolean drawModel(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                                     int x0, int y0, int x1, int y1, float bodyRotationDegrees) {
        int boxW = x1 - x0;
        int boxH = y1 - y0;
        if (boxW < 8 || boxH < 8) {
            return false;
        }
        String skinKey = png.length + ":" + Arrays.hashCode(png) + (slim ? "s" : "w");
        net.minecraft.util.ResourceLocation skin;
        net.minecraft.util.ResourceLocation cape = null;
        try {
            skin = skinTexture(skinKey, png, slim);
            if (capePng != null) {
                cape = capeTexture(capePng);
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
        net.minecraft.client.model.ModelPlayer model;
        if (slim) {
            if (slimModel == null) {
                slimModel = new net.minecraft.client.model.ModelPlayer(0.0F, true);
            }
            model = slimModel;
        } else {
            if (wideModel == null) {
                wideModel = new net.minecraft.client.model.ModelPlayer(0.0F, false);
            }
            model = wideModel;
        }

        boolean cullWasOn = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE);
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        GuiImages.clipBegin(graphics, x0, y0, x1, y1);
        try {
            float scale = boxH * 0.46F;
            float feetY = y1 - boxH * 0.05F;
            net.minecraft.client.renderer.GlStateManager.clear(256);
            net.minecraft.client.renderer.GlStateManager.enableDepth();
            net.minecraft.client.renderer.GlStateManager.enableColorMaterial();
            net.minecraft.client.renderer.GlStateManager.pushMatrix();
            net.minecraft.client.renderer.GlStateManager.translate((x0 + x1) / 2.0F, feetY, 100.0F);
            net.minecraft.client.renderer.GlStateManager.scale(-scale, scale, scale);
            net.minecraft.client.renderer.GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
            net.minecraft.client.renderer.GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
            net.minecraft.client.renderer.RenderHelper.enableStandardItemLighting();
            net.minecraft.client.renderer.GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
            net.minecraft.client.renderer.GlStateManager.rotate(360.0F - bodyRotationDegrees, 0.0F, 1.0F, 0.0F);
            net.minecraft.client.renderer.GlStateManager.enableRescaleNormal();
            net.minecraft.client.renderer.GlStateManager.scale(-1.0F, -1.0F, 1.0F);
            net.minecraft.client.renderer.GlStateManager.translate(0.0F, -1.5078125F, 0.0F);
            net.minecraft.client.renderer.GlStateManager.disableCull();
            net.minecraft.client.renderer.GlStateManager.enableAlpha();
            net.minecraft.client.renderer.GlStateManager.enableBlend();
            net.minecraft.client.renderer.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedHead, model.bipedHeadwear);
            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedBody, model.bipedBodyWear);
            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedLeftArm, model.bipedLeftArmwear);
            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedRightArm, model.bipedRightArmwear);
            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedLeftLeg, model.bipedLeftLegwear);
            net.minecraft.client.model.ModelBase.copyModelAngles(model.bipedRightLeg, model.bipedRightLegwear);
            mc.getTextureManager().bindTexture(skin);
            float f = 0.0625F;
            model.bipedHead.render(f);
            model.bipedBody.render(f);
            model.bipedRightArm.render(f);
            model.bipedLeftArm.render(f);
            model.bipedRightLeg.render(f);
            model.bipedLeftLeg.render(f);
            model.bipedHeadwear.render(f);
            model.bipedBodyWear.render(f);
            model.bipedLeftArmwear.render(f);
            model.bipedRightArmwear.render(f);
            model.bipedLeftLegwear.render(f);
            model.bipedRightLegwear.render(f);
            if (cape != null) {
                mc.getTextureManager().bindTexture(cape);
                net.minecraft.client.renderer.GlStateManager.pushMatrix();
                net.minecraft.client.renderer.GlStateManager.translate(0.0F, 0.0F, 0.125F);
                net.minecraft.client.renderer.GlStateManager.rotate(6.0F, 1.0F, 0.0F, 0.0F);
                net.minecraft.client.renderer.GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
                model.renderCape(f);
                net.minecraft.client.renderer.GlStateManager.popMatrix();
            }
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        } finally {
            net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
            net.minecraft.client.renderer.GlStateManager.disableRescaleNormal();
            net.minecraft.client.renderer.GlStateManager.setActiveTexture(net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit);
            net.minecraft.client.renderer.GlStateManager.disableTexture2D();
            net.minecraft.client.renderer.GlStateManager.setActiveTexture(net.minecraft.client.renderer.OpenGlHelper.defaultTexUnit);
            net.minecraft.client.renderer.GlStateManager.disableDepth();
            if (cullWasOn) {
                net.minecraft.client.renderer.GlStateManager.enableCull();
            } else {
                net.minecraft.client.renderer.GlStateManager.disableCull();
            }
            net.minecraft.client.renderer.GlStateManager.enableTexture2D();
            net.minecraft.client.renderer.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GuiImages.clipEnd(graphics);
        }
        return true;
    }

    private static boolean drawSoftware(GuiGraphicsExtractor graphics, byte[] png, boolean slim, byte[] capePng,
                                        int x0, int y0, int x1, int y1, float bodyRotationDegrees) {
        int guiW = x1 - x0;
        int guiH = y1 - y0;
        if (guiW < 8 || guiH < 8) {
            return false;
        }
        int pw = Math.max(32, Math.min(512, GuiImages.pixels(guiW)));
        int ph = Math.max(32, Math.min(768, GuiImages.pixels(guiH)));
        int yaw = (((Math.round((bodyRotationDegrees + 180.0F) / 2.0F) * 2) % 360) + 360) % 360;
        String skinKey = png.length + ":" + Arrays.hashCode(png) + (slim ? "s" : "w")
                + (capePng == null ? "" : "c" + capePng.length + ":" + Arrays.hashCode(capePng));
        String key = skinKey + ":" + pw + "x" + ph + ":" + yaw;
        GuiImages.Tex tex = PICTURES.get(key);
        if (tex == null) {
            SkinDoc doc = DOCS.get(skinKey);
            if (doc == null) {
                try {
                    doc = SkinDoc.fromPng(png, "preview", slim);
                    if (capePng != null) {
                        doc.setCapePng(capePng);
                    }
                } catch (IOException | RuntimeException e) {
                    return false;
                }
                if (DOCS.size() >= MAX_DOCS) {
                    DOCS.clear();
                }
                DOCS.put(skinKey, doc);
            }
            ModelRaster raster = new ModelRaster(pw * SUPERSAMPLE, ph * SUPERSAMPLE);
            ModelRaster.View view = new ModelRaster.View();
            view.yaw = yaw;
            view.pitch = 0;
            view.zoom = 1.12;
            raster.render(Collections.singletonList(doc), view, null);
            tex = GuiImages.registerRaw(downsample(raster.color, pw * SUPERSAMPLE, pw, ph), pw, ph);
            if (tex == null) {
                return false;
            }
            PICTURES.put(key, tex);
            trim();
        }
        return GuiImages.draw(graphics, tex, x0, y0, guiW, guiH);
    }

    static int[] downsample(int[] src, int srcWidth, int w, int h) {
        int[] out = new int[w * h];
        int n = SUPERSAMPLE * SUPERSAMPLE;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = 0;
                int r = 0;
                int g = 0;
                int b = 0;
                for (int dy = 0; dy < SUPERSAMPLE; dy++) {
                    for (int dx = 0; dx < SUPERSAMPLE; dx++) {
                        int c = src[(y * SUPERSAMPLE + dy) * srcWidth + x * SUPERSAMPLE + dx];
                        int ca = c >>> 24;
                        a += ca;
                        r += ((c >> 16) & 255) * ca;
                        g += ((c >> 8) & 255) * ca;
                        b += (c & 255) * ca;
                    }
                }
                if (a == 0) {
                    out[y * w + x] = 0;
                } else {
                    out[y * w + x] = ((a / n) << 24) | ((r / a) << 16) | ((g / a) << 8) | (b / a);
                }
            }
        }
        return out;
    }

    private static void trim() {
        if (PICTURES.size() <= MAX_PICTURES) {
            return;
        }
        List<String> drop = new ArrayList<String>();
        Iterator<Map.Entry<String, GuiImages.Tex>> it = PICTURES.entrySet().iterator();
        while (PICTURES.size() - drop.size() > MAX_PICTURES && it.hasNext()) {
            Map.Entry<String, GuiImages.Tex> eldest = it.next();
            drop.add(eldest.getKey());
        }
        for (String key : drop) {
            GuiImages.release(PICTURES.remove(key));
        }
    }
}
