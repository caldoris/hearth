package caldoris.hearth.skin.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PlayerGeometry {
    private PlayerGeometry() {
    }

    public enum Part {
        HEAD("Head"), BODY("Body"), RIGHT_ARM("R Arm"), LEFT_ARM("L Arm"), RIGHT_LEG("R Leg"), LEFT_LEG("L Leg");

        private final String label;

        Part(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public Part mirror() {
            switch (this) {
                case RIGHT_ARM: return LEFT_ARM;
                case LEFT_ARM: return RIGHT_ARM;
                case RIGHT_LEG: return LEFT_LEG;
                case LEFT_LEG: return RIGHT_LEG;
                default: return null;
            }
        }
    }

    public enum Face {
        TOP, BOTTOM, FRONT, BACK, RIGHT, LEFT;

        public Face mirror() {
            return this == RIGHT ? LEFT : (this == LEFT ? RIGHT : this);
        }
    }

    public static final class Box {
        private final Part part;
        private final boolean outer;
        private final double x0;
        private final double y0;
        private final double z0;
        private final double x1;
        private final double y1;
        private final double z1;
        private final int u;
        private final int v;
        private final int w;
        private final int h;
        private final int d;

        private int pose;

        public Box(Part part, boolean outer, double x0, double y0, double z0, double x1, double y1, double z1, int u, int v, int w, int h, int d) {
            this.part = part;
            this.outer = outer;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.x1 = x1;
            this.y1 = y1;
            this.z1 = z1;
            this.u = u;
            this.v = v;
            this.w = w;
            this.h = h;
            this.d = d;
        }

        public Part part() { return part; }

        private Box posed(int kind) {
            this.pose = kind;
            return this;
        }

        public boolean outer() { return outer; }

        public double x0() { return x0; }

        public double y0() { return y0; }

        public double z0() { return z0; }

        public double x1() { return x1; }

        public double y1() { return y1; }

        public double z1() { return z1; }

        public int u() { return u; }

        public int v() { return v; }

        public int w() { return w; }

        public int h() { return h; }

        public int d() { return d; }

        public int[] rect(Face face) {
            switch (face) {
                case TOP: return new int[]{u + d, v, w, d};
                case BOTTOM: return new int[]{u + d + w, v, w, d};
                case RIGHT: return new int[]{u, v + d, d, h};
                case FRONT: return new int[]{u + d, v + d, w, h};
                case LEFT: return new int[]{u + d + w, v + d, d, h};
                case BACK: return new int[]{u + 2 * d + w, v + d, w, h};
            }
            throw new IllegalStateException("Unhandled: " + (face));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Box)) return false;
            Box that = (Box) o;
            return java.util.Objects.equals(part, that.part) && outer == that.outer && Double.compare(x0, that.x0) == 0 && Double.compare(y0, that.y0) == 0 && Double.compare(z0, that.z0) == 0 && Double.compare(x1, that.x1) == 0 && Double.compare(y1, that.y1) == 0 && Double.compare(z1, that.z1) == 0 && u == that.u && v == that.v && w == that.w && h == that.h && d == that.d;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { part, outer, x0, y0, z0, x1, y1, z1, u, v, w, h, d });
        }

        @Override
        public String toString() {
            return "Box[" + "part=" + part + ", " + "outer=" + outer + ", " + "x0=" + x0 + ", " + "y0=" + y0 + ", " + "z0=" + z0 + ", " + "x1=" + x1 + ", " + "y1=" + y1 + ", " + "z1=" + z1 + ", " + "u=" + u + ", " + "v=" + v + ", " + "w=" + w + ", " + "h=" + h + ", " + "d=" + d + "]";
        }
    }

    private static Box box(Part part, boolean outer, double cx0, double cy0, double cz0, double cx1, double cy1, double cz1,
                           double inflate, int u, int v, int w, int h, int d) {
        double i = outer ? inflate : 0;
        return new Box(part, outer, cx0 - i, cy0 - i, cz0 - i, cx1 + i, cy1 + i, cz1 + i, u, v, w, h, d);
    }

    public static List<Box> boxes(boolean slim) {
        int aw = slim ? 3 : 4;
        List<Box> list = new ArrayList<>();
        for (int layer = 0; layer < 2; layer++) {
            boolean o = layer == 1;
            list.add(box(Part.HEAD, o, -4, 24, -4, 4, 32, 4, 0.5, o ? 32 : 0, 0, 8, 8, 8));
            list.add(box(Part.BODY, o, -4, 12, -2, 4, 24, 2, 0.25, 16, o ? 32 : 16, 8, 12, 4));
            list.add(box(Part.RIGHT_ARM, o, -4 - aw, 12, -2, -4, 24, 2, 0.25, 40, o ? 32 : 16, aw, 12, 4));
            list.add(box(Part.LEFT_ARM, o, 4, 12, -2, 4 + aw, 24, 2, 0.25, o ? 48 : 32, 48, aw, 12, 4));
            list.add(box(Part.RIGHT_LEG, o, -4, 0, -2, 0, 12, 2, 0.25, 0, o ? 32 : 16, 4, 12, 4));
            list.add(box(Part.LEFT_LEG, o, 0, 0, -2, 4, 12, 2, 0.25, o ? 0 : 16, 48, 4, 12, 4));
        }
        return list;
    }

    public static final int SKIN = 0;
    public static final int CAPE = 1;
    public static final int ELYTRA = 2;
    public static final int SHEET = 3;
    private static final int TURNED = 1;
    private static final int LEFT_WING = 2;
    private static final int RIGHT_WING = 3;

    public static List<Box> boxes(boolean slim, int shape) {
        if (shape == SKIN) {
            return boxes(slim);
        }
        List<Box> list = new ArrayList<>();
        if (shape == CAPE || shape == SHEET) {
            list.add(new Box(Part.BODY, false, -5, 8, -3, 5, 24, -2, 0, 0, 10, 16, 1).posed(TURNED));
        }
        if (shape == ELYTRA || shape == SHEET) {
            list.add(new Box(Part.LEFT_ARM, false, -11, -1, -1, 1, 21, 3, 22, 0, 10, 20, 2).posed(LEFT_WING));
            list.add(new Box(Part.RIGHT_ARM, false, -11, -1, -1, 1, 21, 3, 22, 0, 10, 20, 2).posed(RIGHT_WING));
        }
        return list;
    }

    public static double[] normal(Box b, Face f) {
        double[] n = normal(f);
        if (b.pose == TURNED) {
            return new double[]{-n[0], n[1], -n[2]};
        }
        if (b.pose == LEFT_WING || b.pose == RIGHT_WING) {
            double[] turned = swing(n[0], -n[1], -n[2]);
            return new double[]{b.pose == LEFT_WING ? turned[0] : -turned[0], -turned[1], -turned[2]};
        }
        return n;
    }

    private static double[] swing(double x, double y, double z) {
        double angle = Math.toRadians(15);
        double tiltY = y * Math.cos(angle) - z * Math.sin(angle);
        double tiltZ = y * Math.sin(angle) + z * Math.cos(angle);
        return new double[]{x * Math.cos(angle) + tiltY * Math.sin(angle), tiltY * Math.cos(angle) - x * Math.sin(angle), tiltZ};
    }

    public static double[] point(Box b, Face f, double s, double t) {
        double[] p = flat(b, f, s, t);
        if (b.pose == TURNED) {
            return new double[]{b.x0() + b.x1() - p[0], p[1], b.z0() + b.z1() - p[2]};
        }
        if (b.pose == LEFT_WING || b.pose == RIGHT_WING) {
            double[] turned = swing(p[0], p[1], p[2]);
            double x = 5 + turned[0];
            return new double[]{b.pose == LEFT_WING ? x : -x, 24 - turned[1], -2 - turned[2]};
        }
        return p;
    }

    private static double[] flat(Box b, Face f, double s, double t) {
        if (b.pose == LEFT_WING || b.pose == RIGHT_WING) {
            double x = b.x1() - b.x0();
            double y = b.y1() - b.y0();
            double z = b.z1() - b.z0();
            switch (f) {
                case BACK: return new double[]{b.x1() - s * x, b.y0() + t * y, b.z1()};
                case FRONT: return new double[]{b.x0() + s * x, b.y0() + t * y, b.z0()};
                case RIGHT: return new double[]{b.x0(), b.y0() + t * y, b.z1() - s * z};
                case LEFT: return new double[]{b.x1(), b.y0() + t * y, b.z0() + s * z};
                case TOP: return new double[]{b.x0() + s * x, b.y0(), b.z1() - t * z};
                case BOTTOM: return new double[]{b.x0() + s * x, b.y1(), b.z1() - t * z};
            }
        }
        switch (f) {
            case FRONT: return new double[]{b.x0() + s * (b.x1() - b.x0()), b.y1() - t * (b.y1() - b.y0()), b.z1()};
            case BACK: return new double[]{b.x1() - s * (b.x1() - b.x0()), b.y1() - t * (b.y1() - b.y0()), b.z0()};
            case RIGHT: return new double[]{b.x0(), b.y1() - t * (b.y1() - b.y0()), b.z0() + s * (b.z1() - b.z0())};
            case LEFT: return new double[]{b.x1(), b.y1() - t * (b.y1() - b.y0()), b.z1() - s * (b.z1() - b.z0())};
            case TOP: return new double[]{b.x0() + s * (b.x1() - b.x0()), b.y1(), b.z0() + t * (b.z1() - b.z0())};
            case BOTTOM: return new double[]{b.x1() - s * (b.x1() - b.x0()), b.y0(), b.z0() + t * (b.z1() - b.z0())};
        }
        throw new IllegalStateException("Unhandled: " + (f));
    }

    public static double[] normal(Face f) {
        switch (f) {
            case FRONT: return new double[]{0, 0, 1};
            case BACK: return new double[]{0, 0, -1};
            case RIGHT: return new double[]{-1, 0, 0};
            case LEFT: return new double[]{1, 0, 0};
            case TOP: return new double[]{0, 1, 0};
            case BOTTOM: return new double[]{0, -1, 0};
        }
        throw new IllegalStateException("Unhandled: " + (f));
    }

    private static long key(Face face, double[] p) {
        long x = Math.round(p[0] * 8) + 1000;
        long y = Math.round(p[1] * 8) + 1000;
        long z = Math.round(p[2] * 8) + 1000;
        return (((x * 4096 + y) * 4096 + z) * 8) + face.ordinal();
    }

    private static final Map<Boolean, int[]> MIRRORS = new HashMap<>();

    public static synchronized int[] mirrorTable(boolean slim) {
        int[] cached = MIRRORS.get(slim);
        if (cached != null) {
            return cached;
        }
        List<Box> boxes = boxes(slim);
        Map<Long, Integer> byPoint = new HashMap<>();
        for (Box b : boxes) {
            for (Face f : Face.values()) {
                int[] r = b.rect(f);
                for (int fy = 0; fy < r[3]; fy++) {
                    for (int fx = 0; fx < r[2]; fx++) {
                        byPoint.put(key(f, point(b, f, (fx + 0.5) / r[2], (fy + 0.5) / r[3])), (r[1] + fy) * 64 + r[0] + fx);
                    }
                }
            }
        }
        int[] table = new int[64 * 64];
        java.util.Arrays.fill(table, -1);
        for (Box b : boxes) {
            if (b.part().mirror() == null) {
                continue;
            }
            for (Face f : Face.values()) {
                int[] r = b.rect(f);
                for (int fy = 0; fy < r[3]; fy++) {
                    for (int fx = 0; fx < r[2]; fx++) {
                        double[] p = point(b, f, (fx + 0.5) / r[2], (fy + 0.5) / r[3]);
                        Integer partner = byPoint.get(key(f.mirror(), new double[]{-p[0], p[1], p[2]}));
                        if (partner != null) {
                            table[(r[1] + fy) * 64 + r[0] + fx] = partner;
                        }
                    }
                }
            }
        }
        MIRRORS.put(slim, table);
        return table;
    }
}
