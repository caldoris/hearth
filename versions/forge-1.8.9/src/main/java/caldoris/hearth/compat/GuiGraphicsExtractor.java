package caldoris.hearth.compat;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;

public final class GuiGraphicsExtractor {
    public void enableScissor(int x0, int y0, int x1, int y1) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        int f = new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glScissor(x0 * f, mc.displayHeight - y1 * f, Math.max(0, x1 - x0) * f, Math.max(0, y1 - y0) * f);
    }

    public void disableScissor() {
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
    }

    public static final GuiGraphicsExtractor INSTANCE = new GuiGraphicsExtractor();

    private GuiGraphicsExtractor() {
    }

    public static final class Pose {
        public Pose pushMatrix() {
            GlStateManager.pushMatrix();
            return this;
        }

        public Pose popMatrix() {
            GlStateManager.popMatrix();
            return this;
        }

        public Pose translate(float x, float y) {
            GlStateManager.translate(x, y, 0.0F);
            return this;
        }

        public Pose scale(float x, float y) {
            GlStateManager.scale(x, y, 1.0F);
            return this;
        }
    }

    private final Pose pose = new Pose();

    public Pose pose() {
        return pose;
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        int left = Math.min(x1, x2);
        int right = Math.max(x1, x2);
        int top = Math.min(y1, y2);
        int bottom = Math.max(y1, y2);
        if (left == right || top == bottom) {
            return;
        }
        GlStateManager.disableAlpha();
        Gui.drawRect(left, top, right, bottom, color);
        GlStateManager.enableAlpha();
    }

    public void text(Font font, String text, int x, int y, int color, boolean shadow) {
        font.renderer().drawString(text, x, y, color, shadow);
    }

    public void text(Font font, String text, int x, int y, int color) {
        text(font, text, x, y, color, true);
    }

    public void text(Font font, Component text, int x, int y, int color, boolean shadow) {
        text(font, text.getString(), x, y, color, shadow);
    }
}
