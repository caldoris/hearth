#!/usr/bin/env python3
"""Generates the Java 8 / compat-layer version of Hearth's Fabric UI for the Forge 1.8.9 module."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ui_convert import convert_text

IMPORT_MAP = {
    'net.minecraft.client.Minecraft': 'caldoris.hearth.compat.Minecraft',
    'net.minecraft.client.gui.Font': 'caldoris.hearth.compat.Font',
    'net.minecraft.client.gui.GuiGraphicsExtractor': 'caldoris.hearth.compat.GuiGraphicsExtractor',
    'net.minecraft.client.gui.components.Button': 'caldoris.hearth.compat.Button',
    'net.minecraft.client.gui.components.EditBox': 'caldoris.hearth.compat.EditBox',
    'net.minecraft.client.gui.components.Renderable': 'caldoris.hearth.compat.Renderable',
    'net.minecraft.client.gui.components.AbstractWidget': 'caldoris.hearth.compat.AbstractWidget',
    'net.minecraft.client.gui.components.Tooltip': 'caldoris.hearth.compat.Tooltip',
    'net.minecraft.client.gui.components.events.GuiEventListener': 'caldoris.hearth.compat.GuiEventListener',
    'net.minecraft.client.gui.screens.Screen': 'caldoris.hearth.compat.Screen',
    'net.minecraft.client.gui.screens.ConfirmLinkScreen': 'caldoris.hearth.compat.ConfirmLinkScreen',
    'net.minecraft.client.input.KeyEvent': 'caldoris.hearth.compat.KeyEvent',
    'net.minecraft.client.input.MouseButtonEvent': 'caldoris.hearth.compat.MouseButtonEvent',
    'net.minecraft.client.input.CharacterEvent': 'caldoris.hearth.compat.CharacterEvent',
    'net.minecraft.network.chat.Component': 'caldoris.hearth.compat.Component',
    'net.minecraft.network.chat.MutableComponent': 'caldoris.hearth.compat.MutableComponent',
}
DROP_IMPORTS = ['import net.fabricmc.loader.api.FabricLoader;', 'import caldoris.hearth.mixin.client.ScreenAccessor;']

def common(s):
    for old, new in IMPORT_MAP.items():
        s = s.replace(f'import {old};', f'import {new};')
    for d in DROP_IMPORTS:
        s = s.replace(d + '\n', '')
    s = s.replace('FabricLoader.getInstance().getConfigDir()', 'caldoris.hearth.platform.Platform.get().configDir()')
    s = s.replace('FabricLoader.getInstance().getGameDir()', 'caldoris.hearth.platform.Platform.get().configDir().getParent()')
    s = re.sub(r'\(\(ScreenAccessor\) \(Object\) this\)\.invokeClearWidgets\(\)', 'clearWidgets()', s)
    s = re.sub(r'\(\(ScreenAccessor\) \(Object\) this\)\.invokeAddRenderableOnly\(', 'addRenderableOnly(', s)
    s = re.sub(r'\(\(ScreenAccessor\) \(Object\) this\)\.invokeAddRenderableWidget\(', 'addRenderableWidget(', s)
    s = s.replace('This game version changed: hiding may not work. Update the mod.', "Hiding isn't working here: see /hearthhider")
    s = s.replace('Hidden mods can\'t be seen by servers.', "Servers can't see hidden mods (FML tag stays)")
    return s

def surgery_gui_images(s):
    marker = '    public static double guiScale()'
    head = s[:s.index(marker)]
    head = re.sub(r'import com\.mojang\.blaze3d\.platform\.NativeImage;\n', '', head)
    head = re.sub(r'import net\.minecraft\.client\.Minecraft;\n', '', head)
    head = re.sub(r'import net\.minecraft\.client\.renderer\.texture\.DynamicTexture;\n', '', head)
    head = re.sub(r'import net\.minecraft\.resources\.Identifier;\n', '', head)
    head = head.replace('import net.minecraft.client.gui.GuiGraphicsExtractor;', 'import caldoris.hearth.compat.GuiGraphicsExtractor;')
    old_tex = '    public record Tex(Identifier id, int width, int height) {\n    }'
    assert old_tex in head
    head = head.replace(old_tex, '''    public static final class Tex {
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
    }''')
    tail = '''\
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
'''
    return head + tail

def surgery_head_icon(s):
    s = re.sub(r'import net\.minecraft\.client\.Minecraft;\n', '', s)
    s = s.replace('import net.minecraft.client.gui.GuiGraphicsExtractor;', 'import caldoris.hearth.compat.GuiGraphicsExtractor;')
    s = s.replace('import net.minecraft.client.gui.components.Renderable;', 'import caldoris.hearth.compat.Renderable;')
    for imp in ('import net.minecraft.world.entity.player.PlayerSkin;\n', 'import net.minecraft.world.item.component.ResolvableProfile;\n',
                'import org.slf4j.Logger;\n', 'import org.slf4j.LoggerFactory;\n', 'import java.lang.reflect.Method;\n',
                'import java.lang.reflect.Modifier;\n', 'import java.util.concurrent.atomic.AtomicBoolean;\n'):
        assert imp in s, imp
        s = s.replace(imp, '')
    a = s.index('    private static final Logger LOGGER')
    b = s.index('    private static final int SIZE = 16;')
    s = s[:a] + s[b:]
    a = s.index('    private static final String[] FACE_CLASS_CANDIDATES')
    b = s.index('    private int x;')
    s = s[:a] + s[b:]
    s = s.replace('    private ResolvableProfile profile;\n    private boolean headFailed;\n', '')
    a = s.index('    private void tryDrawRealHead(GuiGraphicsExtractor graphics) {')
    s = s[:a] + '''    private void tryDrawRealHead(GuiGraphicsExtractor graphics) {
        if (uuid == null) {
            return;
        }
        try {
            HeadSkins.drawFace(uuid, username, x, y, SIZE);
        } catch (RuntimeException e) {
        }
    }
}
'''
    return s

SOURCES = [
    ('client/HomeStyle.java', None), ('client/ChatPanel.java', None), ('client/ChatImages.java', None), ('client/PixelIcons.java', None),
    ('client/ImageTools.java', None), ('client/ScreenshotWatcher.java', None), ('client/screen/SocialScreen.java', None), ('client/screen/ChatTabsScreen.java', None), ('client/ChatTabBar.java', None), ('client/CursorHover.java', None), ('client/TextInput.java', None), ('client/screen/CapeEditorScreen.java', None), ('client/screen/CapeProvidersScreen.java', None), ('client/screen/CapeShelfScreen.java', None), ('client/screen/CapeEditDialog.java', None), ('client/SendTargets.java', None), ('client/TextTools.java', None),
    ('client/screen/SkinEditorScreen.java', None), ('client/screen/SkinLibraryScreen.java', None), ('skin/SkinPreview.java', None),
    ('client/screen/ScreenshotsScreen.java', None), ('client/screen/ScreenshotEditorScreen.java', None),
    ('client/GuiImages.java', surgery_gui_images), ('client/PlayerHeadIcon.java', surgery_head_icon),
]

def generate(src_root, dst_root):
    import shutil
    shutil.rmtree(dst_root, ignore_errors=True)
    for rel, surgery in SOURCES:
        s = open(os.path.join(src_root, rel)).read()
        s = common(s)
        if surgery:
            s = surgery(s)
        s, m1, m2 = convert_text(s, rel)
        if m1 or m2:
            print('MANUAL', rel, m1, m2)
        out = os.path.join(dst_root, rel)
        os.makedirs(os.path.dirname(out), exist_ok=True)
        open(out, 'w').write(s)

if __name__ == '__main__':
    generate(sys.argv[1], sys.argv[2])
