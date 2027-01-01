package caldoris.hearth.cape;

import javax.imageio.ImageIO;
import caldoris.hearth.skin.editor.PlayerGeometry;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CapeRender {
    public static final int SKIN = 0;
    public static final int CAPE = 1;
    public static final int FLIPPED_CAPE = 2;

    private final List<Quad> quads = new ArrayList<>();
    private final BufferedImage skin;
    private final BufferedImage cape;
    private final double yaw;
    private final double scale;
    private final double centerX;
    private final double centerY;

    private CapeRender(BufferedImage skin, BufferedImage cape, double yaw, double scale, double centerX, double centerY) {
        this.skin = skin;
        this.cape = cape;
        this.yaw = yaw;
        this.scale = scale;
        this.centerX = centerX;
        this.centerY = centerY;
    }

    public static final class Quad {
        public final int texture;
        public final float x;
        public final float y;
        public final float ax;
        public final float ay;
        public final float bx;
        public final float by;
        public final int u;
        public final int v;
        public final int width;
        public final int height;
        private final double depth;

        private Quad(int texture, double x, double y, double ax, double ay, double bx, double by, int u, int v, int width,
                     int height, double depth) {
            this.texture = texture;
            this.x = (float) x;
            this.y = (float) y;
            this.ax = (float) ax;
            this.ay = (float) ay;
            this.bx = (float) bx;
            this.by = (float) by;
            this.u = u;
            this.v = v;
            this.width = width;
            this.height = height;
            this.depth = depth;
        }
    }

    public static BufferedImage read(byte[] png) {
        try {
            return png == null ? null : ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException e) {
            return null;
        }
    }

    public static BufferedImage plainElytra() {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 20; y++) {
            int inset = y < 3 ? 3 - y : y > 9 ? (y - 9) / 2 : 0;
            for (int x = 0; x < 10 - inset; x++) {
                boolean rib = x == 0 || x == 9 - inset || (x + y / 3) % 4 == 0;
                image.setRGB(36 + x, 2 + y, rib ? 0xFF6E6E80 : 0xFF9292A4);
                image.setRGB(33 - x, 2 + y, 0xFF77778A);
            }
        }
        return image;
    }

    public static BufferedImage flip(BufferedImage image) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                out.setRGB(x, y, image.getRGB(image.getWidth() - 1 - x, y));
            }
        }
        return out;
    }

    public static List<Quad> quads(BufferedImage skin, BufferedImage cape, boolean elytra, boolean slim, double yaw,
                                   double scale, double centerX, double centerY) {
        CapeRender render = new CapeRender(skin, cape, yaw, scale, centerX, centerY);
        if (skin != null) {
            render.body(slim);
        }
        if (cape != null && !elytra) {
            render.box(-5, 8, 2.3, 10, 16, 1, 0, 0, CAPE, true, 0);
        }
        Collections.sort(render.quads, (a, b) -> Double.compare(a.depth, b.depth));
        if (cape != null && elytra) {
            render.wings();
        }
        return render.quads;
    }

    private void wings() {
        List<PlayerGeometry.Box> boxes = PlayerGeometry.boxes(false, PlayerGeometry.ELYTRA);
        for (int pass = 0; pass < 2; pass++) {
            for (int side = 0; side < boxes.size(); side++) {
                for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                    PlayerGeometry.Box box = boxes.get(side);
                    double[] n = PlayerGeometry.normal(box, face);
                    boolean outer = face == PlayerGeometry.Face.BACK;
                    if (n[0] * Math.sin(yaw) - n[2] * Math.cos(yaw) <= 0.0001 || pass == 1 && !outer) {
                        continue;
                    }
                    wingFace(box, face, pass == 0 ? 0 : side == 0 ? 1 : -1);
                }
            }
        }
    }

    private void wingFace(PlayerGeometry.Box box, PlayerGeometry.Face face, int keep) {
        int unit = Math.max(1, cape.getWidth() / 64);
        int[] r = box.rect(face);
        int width = r[2] * unit;
        int height = r[3] * unit;
        double[] origin = PlayerGeometry.point(box, face, 0, 0);
        double[] right = PlayerGeometry.point(box, face, 1, 0);
        double[] down = PlayerGeometry.point(box, face, 0, 1);
        double[] across = {(right[0] - origin[0]) / width, (right[1] - origin[1]) / width, (right[2] - origin[2]) / width};
        double[] along = {(down[0] - origin[0]) / height, (down[1] - origin[1]) / height, (down[2] - origin[2]) / height};
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int u = r[0] * unit + column;
                int v = r[1] * unit + row;
                if (u >= cape.getWidth() || v >= cape.getHeight() || (cape.getRGB(u, v) >>> 24) < 16) {
                    continue;
                }
                double x = origin[0] + across[0] * column + along[0] * row;
                double low = x + Math.min(0, across[0]) + Math.min(0, along[0]);
                double high = x + Math.max(0, across[0]) + Math.max(0, along[0]);
                if (keep == 0 || keep > 0 && low >= 0 || keep < 0 && high <= 0) {
                    piece(origin, across, along, column, row, 0, 1, 0, 1, u, v);
                    continue;
                }
                if (keep > 0 && high <= 0 || keep < 0 && low >= 0) {
                    continue;
                }
                for (int slice = 0; slice < 6; slice++) {
                    double middle = x + along[0] * (slice + 0.5) / 6;
                    double cut = Math.abs(across[0]) < 1.0e-9 ? 0 : Math.max(0, Math.min(1, -middle / across[0]));
                    boolean after = across[0] * keep > 0;
                    double from = after ? cut : 0;
                    double to = after ? 1 : cut;
                    if (to - from > 0.02) {
                        piece(origin, across, along, column, row, from, to, slice / 6.0, (slice + 1) / 6.0, u, v);
                    }
                }
            }
        }
    }

    private void piece(double[] origin, double[] across, double[] along, int column, int row, double s0, double s1,
                       double t0, double t1, int u, int v) {
        double[][] corners = new double[3][];
        double[][] at = {{s0, t0}, {s1, t0}, {s0, t1}};
        for (int i = 0; i < 3; i++) {
            double s = column + at[i][0];
            double t = row + at[i][1];
            corners[i] = project(-(origin[0] + across[0] * s + along[0] * t), origin[1] + across[1] * s + along[1] * t,
                    -(origin[2] + across[2] * s + along[2] * t));
        }
        double x = corners[0][0];
        double y = corners[0][1];
        double ax = corners[1][0] - x;
        double ay = corners[1][1] - y;
        double bx = corners[2][0] - x;
        double by = corners[2][1] - y;
        int texture = CAPE;
        if (ax * by - ay * bx < 0) {
            x += ax;
            y += ay;
            ax = -ax;
            ay = -ay;
            texture = FLIPPED_CAPE;
            u = cape.getWidth() - 1 - u;
        }
        if (ax * by - ay * bx > 0.0001) {
            quads.add(new Quad(texture, x, y, ax, ay, bx, by, u, v, 1, 1, 0));
        }
    }

    private void body(boolean slim) {
        boolean legacy = skin.getHeight() * 2 == skin.getWidth();
        int arm = slim ? 3 : 4;
        box(-4, 24, -4, 8, 8, 8, 0, 0, SKIN, false, 0);
        box(-4, 12, -2, 8, 12, 4, 16, 16, SKIN, false, 0);
        box(4, 12, -2, arm, 12, 4, 40, 16, SKIN, false, 0);
        box(-4 - arm, 12, -2, arm, 12, 4, legacy ? 40 : 32, legacy ? 16 : 48, SKIN, false, 0);
        box(0, 0, -2, 4, 12, 4, 0, 16, SKIN, false, 0);
        box(-4, 0, -2, 4, 12, 4, legacy ? 0 : 16, legacy ? 16 : 48, SKIN, false, 0);
        box(-4, 24, -4, 8, 8, 8, 32, 0, SKIN, false, 0.5);
        if (!legacy) {
            box(-4, 12, -2, 8, 12, 4, 16, 32, SKIN, false, 0.25);
            box(4, 12, -2, arm, 12, 4, 40, 32, SKIN, false, 0.25);
            box(-4 - arm, 12, -2, arm, 12, 4, 48, 48, SKIN, false, 0.25);
            box(0, 0, -2, 4, 12, 4, 0, 32, SKIN, false, 0.25);
            box(-4, 0, -2, 4, 12, 4, 0, 48, SKIN, false, 0.25);
        }
    }

    private void box(double x, double y, double z, int w, int h, int d, int u, int v, int texture, boolean turned,
                     double grow) {
        double x0 = x - grow;
        double x1 = x + w + grow;
        double y0 = y - grow;
        double y1 = y + h + grow;
        double z0 = z - grow;
        double z1 = z + d + grow;
        int[][] uv = {
                {u + d, v + d, w, h}, {u + 2 * d + w, v + d, w, h}, {u, v + d, d, h},
                {u + d + w, v + d, d, h}, {u + d, v, w, d}, {u + d + w, v, w, d}};
        double[][][] corners = {
                {{x1, y1, z0}, {x0, y1, z0}, {x1, y0, z0}},
                {{x0, y1, z1}, {x1, y1, z1}, {x0, y0, z1}},
                {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z1}},
                {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z0}},
                {{x1, y1, z1}, {x0, y1, z1}, {x1, y1, z0}},
                {{x1, y0, z0}, {x0, y0, z0}, {x1, y0, z1}}};
        if (turned) {
            int[] front = uv[0];
            uv[0] = uv[1];
            uv[1] = front;
        }
        for (int f = 0; f < 6; f++) {
            double[][] p = new double[3][];
            for (int c = 0; c < 3; c++) {
                p[c] = project(corners[f][c][0], corners[f][c][1], corners[f][c][2]);
            }
            add(p, uv[f], texture);
        }
    }

    private double[] project(double px, double py, double pz) {
        double rx = px * Math.cos(yaw) + pz * Math.sin(yaw);
        double rz = -px * Math.sin(yaw) + pz * Math.cos(yaw);
        return new double[]{centerX + rx * scale, centerY - (py - 16) * scale, rz};
    }

    private void add(double[][] p, int[] uv, int texture) {
        BufferedImage image = texture == SKIN ? skin : cape;
        int unit = Math.max(1, image.getWidth() / 64);
        int u = uv[0] * unit;
        int v = uv[1] * unit;
        int width = uv[2] * unit;
        int height = uv[3] * unit;
        double ax = p[1][0] - p[0][0];
        double ay = p[1][1] - p[0][1];
        double bx = p[2][0] - p[0][0];
        double by = p[2][1] - p[0][1];
        if (ax * by - ay * bx < 0.01 || u + width > image.getWidth() || v + height > image.getHeight()) {
            return;
        }
        quads.add(new Quad(texture, p[0][0], p[0][1], ax, ay, bx, by, u, v, width, height, (p[1][2] + p[2][2]) / 2));
    }

    public static int[] paint(List<Quad> quads, BufferedImage skin, BufferedImage cape, int width, int height) {
        int[] out = new int[width * height];
        BufferedImage flipped = cape == null ? null : flip(cape);
        for (Quad quad : quads) {
            BufferedImage image = quad.texture == SKIN ? skin : quad.texture == CAPE ? cape : flipped;
            double det = quad.ax * quad.by - quad.ay * quad.bx;
            int minX = (int) Math.max(0, Math.floor(quad.x + Math.min(0, quad.ax) + Math.min(0, quad.bx)));
            int maxX = (int) Math.min(width - 1, Math.ceil(quad.x + Math.max(0, quad.ax) + Math.max(0, quad.bx)));
            int minY = (int) Math.max(0, Math.floor(quad.y + Math.min(0, quad.ay) + Math.min(0, quad.by)));
            int maxY = (int) Math.min(height - 1, Math.ceil(quad.y + Math.max(0, quad.ay) + Math.max(0, quad.by)));
            for (int y = minY; y <= maxY; y++) {
                for (int x = minX; x <= maxX; x++) {
                    double dx = x + 0.5 - quad.x;
                    double dy = y + 0.5 - quad.y;
                    double s = (dx * quad.by - dy * quad.bx) / det;
                    double t = (quad.ax * dy - quad.ay * dx) / det;
                    if (s < 0 || s >= 1 || t < 0 || t >= 1) {
                        continue;
                    }
                    int argb = image.getRGB(quad.u + (int) (s * quad.width), quad.v + (int) (t * quad.height));
                    if ((argb >>> 24) >= 16) {
                        out[y * width + x] = 0xFF000000 | argb;
                    }
                }
            }
        }
        return out;
    }
}
