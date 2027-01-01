package caldoris.hearth.skin.editor;

import caldoris.hearth.skin.editor.PlayerGeometry.Box;
import caldoris.hearth.skin.editor.PlayerGeometry.Face;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

public final class ModelRaster {
    public static final class View {
        public double yaw = 25;
        public double pitch = 12;
        public double zoom = 1.0;
        public double panX = 0;
        public double panY = 0;
        public boolean showBase = true;
        public boolean showOuter = true;
        public final boolean[] partVisible = {true, true, true, true, true, true};
        public int highlightHit = -1;
        public boolean grid = false;
        public int hoverStyle = 0;
        public boolean outlineOnly;
    }

    public final int width;
    public final int height;
    public final int[] color;
    public final int[] hit;
    private final float[] depthColor;
    private final float[] depthHit;

    public ModelRaster(int width, int height) {
        this.width = width;
        this.height = height;
        this.color = new int[width * height];
        this.hit = new int[width * height];
        this.depthColor = new float[width * height];
        this.depthHit = new float[width * height];
    }

    public static int code(int doc, int box, int face, int pixel) {
        return (1 << 30) | (doc << 19) | (box << 15) | (face << 12) | pixel;
    }

    public static boolean isHit(int code) {
        return code >= 0 && (code & (1 << 30)) != 0;
    }

    public static int docOf(int code) {
        return (code >> 19) & 3;
    }

    public static int boxOf(int code) {
        return (code >> 15) & 15;
    }

    public static int faceOf(int code) {
        return (code >> 12) & 7;
    }

    public static int pixelOf(int code) {
        return code & 4095;
    }

    public static double offsetX(int i, int n) {
        if (n <= 1) {
            return 0;
        }
        if (n == 2) {
            return i == 0 ? -14 : 14;
        }
        return (i - 1) * 24;
    }

    private double[] project(View v, double[] p, double offsetX) {
        double x = p[0] + offsetX;
        double y = p[1] - 16;
        double z = p[2];
        double yaw = Math.toRadians(v.yaw);
        double pitch = Math.toRadians(v.pitch);
        double x1 = x * Math.cos(yaw) + z * Math.sin(yaw);
        double z1 = -x * Math.sin(yaw) + z * Math.cos(yaw);
        double y2 = y * Math.cos(pitch) - z1 * Math.sin(pitch);
        double z2 = y * Math.sin(pitch) + z1 * Math.cos(pitch);
        double scale = height * 0.82 / 32.0 * v.zoom;
        return new double[]{width / 2.0 + x1 * scale + v.panX, height / 2.0 - y2 * scale + v.panY, z2};
    }

    private double[] rotateNormal(View v, double[] n) {
        double yaw = Math.toRadians(v.yaw);
        double pitch = Math.toRadians(v.pitch);
        double x1 = n[0] * Math.cos(yaw) + n[2] * Math.sin(yaw);
        double z1 = -n[0] * Math.sin(yaw) + n[2] * Math.cos(yaw);
        double y2 = n[1] * Math.cos(pitch) - z1 * Math.sin(pitch);
        double z2 = n[1] * Math.sin(pitch) + z1 * Math.cos(pitch);
        return new double[]{x1, y2, z2};
    }

    private static final int BODY_BOXES = PlayerGeometry.boxes(false).size();

    private int[] solidCell;
    private int[] emptyCell;
    private float[] emptyDepth;
    private boolean gridOn;

    public void render(List<SkinDoc> docs, View view, BitSet selection) {
        gridOn = view.grid;
        if (solidCell == null) {
            solidCell = new int[width * height];
            emptyCell = new int[width * height];
            emptyDepth = new float[width * height];
        }
        Arrays.fill(solidCell, -1);
        Arrays.fill(emptyCell, -1);
        Arrays.fill(emptyDepth, -1e9f);
        Arrays.fill(color, 0);
        Arrays.fill(hit, -1);
        Arrays.fill(depthColor, -1e9f);
        Arrays.fill(depthHit, -1e9f);
        for (int d = 0; d < docs.size(); d++) {
            SkinDoc doc = docs.get(d);
            List<Box> boxes = doc.boxes();
            double offset = doc.shape == PlayerGeometry.SKIN ? offsetX(d, docs.size()) : -offsetX(d, docs.size());
            for (int b = 0; b < boxes.size(); b++) {
                Box box = boxes.get(b);
                if (!view.partVisible[box.part().ordinal()]) {
                    continue;
                }
                if (box.outer() ? !view.showOuter : !view.showBase) {
                    continue;
                }
                for (Face face : Face.values()) {
                    rasterFace(doc, d, box, b, face, offset, view, selection);
                }
            }
            if (doc.capePixels != null && view.partVisible[PlayerGeometry.Part.BODY.ordinal()] && view.showBase) {
                SkinDoc capeDoc = new SkinDoc("cape", false);
                System.arraycopy(doc.capeSheet(), 0, capeDoc.pixels, 0, 64 * 64);
                for (Face face : Face.values()) {
                    rasterFace(capeDoc, d, CAPE_BOX, boxes.size(), face, offset, view, selection);
                }
            }
        }
        for (int i = 0; i < emptyCell.length; i++) {
            if (hit[i] == -1) {
                hit[i] = emptyCell[i];
            }
            if (emptyDepth[i] <= depthColor[i]) {
                emptyCell[i] = -1;
            }
        }
        if (gridOn) {
            drawGrid();
        }
        drawSelection(view, selection);
        drawHover(view);
    }

    private void drawGrid() {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if (edge(emptyCell, x, y, i)) {
                    color[i] = color[i] == 0 ? 0xB0808080 : blend(color[i], 0xFF808080, 0.6f);
                } else if (edge(solidCell, x, y, i)) {
                    color[i] = color[i] == 0 ? 0x90000000 : blend(color[i], 0xFF000000, 0.35f);
                }
            }
        }
    }

    private boolean edge(int[] cell, int x, int y, int i) {
        int here = cell[i];
        int left = x > 0 ? cell[i - 1] : -1;
        int up = y > 0 ? cell[i - width] : -1;
        return here >= 0 ? here != left || here != up : left >= 0 || up >= 0;
    }

    private static boolean selectedCell(int cell, BitSet selection) {
        return cell >= 0 && boxOf(cell) < BODY_BOXES && selection.get(docOf(cell) * 4096 + pixelOf(cell));
    }

    private void drawSelection(View view, BitSet selection) {
        if (selection == null || selection.isEmpty()) {
            return;
        }
        boolean[] mark = new boolean[color.length];
        for (int i = 0; i < mark.length; i++) {
            mark[i] = selectedCell(solidCell[i], selection) || selectedCell(emptyCell[i], selection);
        }
        for (int i = 0; i < mark.length; i++) {
            if (!view.outlineOnly) {
                if (mark[i]) {
                    color[i] = color[i] == 0 ? 0x604D8DFF : blend(color[i], 0xFF4D8DFF, 0.22f);
                }
            } else if (!mark[i]) {
                if (near(mark, i, 1)) {
                    color[i] = 0xFFFFFFFF;
                } else if (near(mark, i, 2)) {
                    color[i] = 0xFF000000;
                }
            }
        }
    }

    private boolean near(boolean[] mark, int i, int distance) {
        int x = i % width;
        return (x >= distance && mark[i - distance]) || (x + distance < width && mark[i + distance])
                || (i >= distance * width && mark[i - distance * width]) || (i + distance * width < mark.length && mark[i + distance * width]);
    }

    private void drawHover(View view) {
        int hovered = view.highlightHit;
        if (hovered < 0 || view.hoverStyle == 2) {
            return;
        }
        boolean[] mark = new boolean[color.length];
        for (int i = 0; i < mark.length; i++) {
            mark[i] = solidCell[i] == hovered || emptyCell[i] == hovered;
        }
        for (int i = 0; i < mark.length; i++) {
            if (view.hoverStyle == 0) {
                if (mark[i]) {
                    color[i] = color[i] == 0 ? 0x30FFFFFF : blend(color[i], 0xFFFFFFFF, 0.18f);
                }
            } else if (mark[i]) {
                if (edgeOfMark(mark, i)) {
                    color[i] = 0xFFFFFFFF;
                }
            } else if (near(mark, i, 1)) {
                color[i] = 0xFF000000;
            }
        }
    }

    private boolean edgeOfMark(boolean[] mark, int i) {
        int x = i % width;
        return x == 0 || x == width - 1 || i < width || i >= mark.length - width
                || !mark[i - 1] || !mark[i + 1] || !mark[i - width] || !mark[i + width];
    }

    private static final Box CAPE_BOX = new Box(PlayerGeometry.Part.BODY, false, -5, 8, -3, 5, 24, -2, 0, 0, 10, 16, 1);

    private void rasterFace(SkinDoc doc, int d, Box box, int b, Face face, double offset, View view, BitSet selection) {
        double[] normal = rotateNormal(view, PlayerGeometry.normal(box, face));
        if (doc.shape == PlayerGeometry.SKIN ? normal[2] <= 0.0001 : Math.abs(normal[2]) <= 0.0001) {
            return;
        }
        double[] o = project(view, PlayerGeometry.point(box, face, 0, 0), offset);
        double[] sEnd = project(view, PlayerGeometry.point(box, face, 1, 0), offset);
        double[] tEnd = project(view, PlayerGeometry.point(box, face, 0, 1), offset);
        double sx = sEnd[0] - o[0], sy = sEnd[1] - o[1], sz = sEnd[2] - o[2];
        double tx = tEnd[0] - o[0], ty = tEnd[1] - o[1], tz = tEnd[2] - o[2];
        double det = sx * ty - sy * tx;
        if (Math.abs(det) < 1e-9) {
            return;
        }
        double minX = Math.min(Math.min(o[0], o[0] + sx), Math.min(o[0] + tx, o[0] + sx + tx));
        double maxX = Math.max(Math.max(o[0], o[0] + sx), Math.max(o[0] + tx, o[0] + sx + tx));
        double minY = Math.min(Math.min(o[1], o[1] + sy), Math.min(o[1] + ty, o[1] + sy + ty));
        double maxY = Math.max(Math.max(o[1], o[1] + sy), Math.max(o[1] + ty, o[1] + sy + ty));
        int x0 = Math.max(0, (int) Math.floor(minX));
        int x1 = Math.min(width - 1, (int) Math.ceil(maxX));
        int y0 = Math.max(0, (int) Math.floor(minY));
        int y1 = Math.min(height - 1, (int) Math.ceil(maxY));
        int[] rect = box.rect(face);
        double facing = normal[2] < 0 ? -1 : 1;
        double light = 0.55 + 0.45 * Math.max(0, facing * (normal[0] * -0.35 + normal[1] * 0.75 + normal[2] * 0.55));
        int faceCode = face.ordinal();
        for (int py = y0; py <= y1; py++) {
            for (int px = x0; px <= x1; px++) {
                double ax = px + 0.5 - o[0];
                double ay = py + 0.5 - o[1];
                double s = (ax * ty - ay * tx) / det;
                double t = (ay * sx - ax * sy) / det;
                if (s < 0 || s >= 1 || t < 0 || t >= 1) {
                    continue;
                }
                float depth = (float) (o[2] + s * sz + t * tz);
                int fx = (int) (s * rect[2]);
                int fy = (int) (t * rect[3]);
                int pixel = (rect[1] + fy) * 64 + rect[0] + fx;
                int i = py * width + px;
                if (depth > depthHit[i] && (doc.shape == PlayerGeometry.SKIN || (doc.pixels[pixel] >>> 24) >= 8)) {
                    depthHit[i] = depth;
                    hit[i] = code(d, b, faceCode, pixel);
                }
                int argb = doc.pixels[pixel];
                int cell = code(d, b, faceCode, pixel);
                if ((argb >>> 24) < 8) {
                    if (depth > emptyDepth[i] && b < BODY_BOXES) {
                        emptyDepth[i] = depth;
                        emptyCell[i] = cell;
                    }
                    continue;
                }
                if (depth <= depthColor[i]) {
                    continue;
                }
                depthColor[i] = depth;
                solidCell[i] = cell;
                int r = (int) (((argb >> 16) & 255) * light);
                int g = (int) (((argb >> 8) & 255) * light);
                int bl = (int) ((argb & 255) * light);
                int out = 0xFF000000 | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, bl);
                color[i] = out;
            }
        }
    }

    private static int blend(int base, int tint, float amount) {
        int r = (int) (((base >> 16) & 255) * (1 - amount) + ((tint >> 16) & 255) * amount);
        int g = (int) (((base >> 8) & 255) * (1 - amount) + ((tint >> 8) & 255) * amount);
        int b = (int) ((base & 255) * (1 - amount) + (tint & 255) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
