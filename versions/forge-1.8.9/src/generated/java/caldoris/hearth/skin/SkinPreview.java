package caldoris.hearth.skin;

import caldoris.hearth.compat.GuiGraphicsExtractor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class SkinPreview {
    public static final int WIDTH = 16;
    public static final int HEIGHT = 32;

    private static final class Rect {
        private final int x;
        private final int y;
        private final int w;
        private final int h;
        private final int argb;

        public Rect(int x, int y, int w, int h, int argb) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.argb = argb;
        }

        public int x() { return x; }

        public int y() { return y; }

        public int w() { return w; }

        public int h() { return h; }

        public int argb() { return argb; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Rect)) return false;
            Rect that = (Rect) o;
            return x == that.x && y == that.y && w == that.w && h == that.h && argb == that.argb;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { x, y, w, h, argb });
        }

        @Override
        public String toString() {
            return "Rect[" + "x=" + x + ", " + "y=" + y + ", " + "w=" + w + ", " + "h=" + h + ", " + "argb=" + argb + "]";
        }
    }

    private final List<Rect> rects = new ArrayList<>();

    private SkinPreview() {
    }

    public static SkinPreview of(byte[] png, boolean slim) {
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (image == null || image.getWidth() < 64 || image.getHeight() < 32) {
            return null;
        }
        SkinPreview preview = new SkinPreview();
        preview.build(image, slim);
        return preview;
    }

    private void build(BufferedImage img, boolean slim) {
        boolean modern = img.getHeight() >= 64;
        int armWidth = slim ? 3 : 4;
        int rightArmX = slim ? 1 : 0;

        region(img, 8, 8, 8, 8, 4, 0, false, true);
        region(img, 20, 20, 8, 12, 4, 8, false, true);
        region(img, 44, 20, armWidth, 12, rightArmX, 8, false, true);
        region(img, 4, 20, 4, 12, 4, 20, false, true);
        if (modern) {
            region(img, 36, 52, armWidth, 12, 12, 8, false, true);
            region(img, 20, 52, 4, 12, 8, 20, false, true);
        } else {
            region(img, 44, 20, armWidth, 12, 12, 8, true, true);
            region(img, 4, 20, 4, 12, 8, 20, true, true);
        }

        region(img, 40, 8, 8, 8, 4, 0, false, false);
        if (modern) {
            region(img, 20, 36, 8, 12, 4, 8, false, false);
            region(img, 44, 36, armWidth, 12, rightArmX, 8, false, false);
            region(img, 52, 52, armWidth, 12, 12, 8, false, false);
            region(img, 4, 36, 4, 12, 4, 20, false, false);
            region(img, 4, 52, 4, 12, 8, 20, false, false);
        }
    }

    private void region(BufferedImage img, int sx, int sy, int w, int h, int dx, int dy, boolean mirror, boolean opaque) {
        if (sx + w > img.getWidth() || sy + h > img.getHeight()) {
            return;
        }
        for (int row = 0; row < h; row++) {
            int runStart = -1;
            int runColor = 0;
            for (int col = 0; col <= w; col++) {
                int color = 0;
                boolean visible = false;
                if (col < w) {
                    int sourceCol = mirror ? (w - 1 - col) : col;
                    color = img.getRGB(sx + sourceCol, sy + row);
                    if (opaque) {
                        color |= 0xFF000000;
                    }
                    visible = (color >>> 24) != 0;
                }
                if (runStart >= 0 && (!visible || color != runColor)) {
                    rects.add(new Rect(dx + runStart, dy + row, col - runStart, 1, runColor));
                    runStart = -1;
                }
                if (visible && runStart < 0) {
                    runStart = col;
                    runColor = color;
                }
            }
        }
    }

    public void draw(GuiGraphicsExtractor graphics, int x, int y, int scale) {
        for (Rect r : rects) {
            graphics.fill(x + r.x() * scale, y + r.y() * scale,
                    x + (r.x() + r.w()) * scale, y + (r.y() + r.h()) * scale, r.argb());
        }
    }
}
