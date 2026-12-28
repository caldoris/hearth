package caldoris.hearth.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

final class CursorArt {
    private static final double DESIGN = 32.0;

    private CursorArt() {
    }

    static final double HAND_HOT_X = 13.0 / DESIGN;
    static final double HAND_HOT_Y = 2.5 / DESIGN;
    static final double IBEAM_HOT_X = 0.5;
    static final double IBEAM_HOT_Y = 0.5;

    private static Graphics2D canvas(BufferedImage image, int size) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(size / DESIGN, size / DESIGN);
        return g;
    }

    private static int[] pixels(BufferedImage image, int size) {
        int[] out = new int[size * size];
        image.getRGB(0, 0, size, size, out, 0, size);
        return out;
    }

    static int[] hand(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas(image, size);
        Area hand = new Area();
        hand.add(new Area(new RoundRectangle2D.Double(10.5, 2.5, 5.0, 16.0, 5.0, 5.0)));
        hand.add(new Area(new RoundRectangle2D.Double(15.5, 11.0, 4.6, 9.0, 4.6, 4.6)));
        hand.add(new Area(new RoundRectangle2D.Double(20.0, 12.5, 4.6, 9.0, 4.6, 4.6)));
        hand.add(new Area(new RoundRectangle2D.Double(24.5, 14.5, 4.2, 8.0, 4.2, 4.2)));
        hand.add(new Area(new RoundRectangle2D.Double(10.5, 15.0, 18.2, 13.0, 7.0, 7.0)));
        Shape thumb = AffineTransform.getRotateInstance(Math.toRadians(-28), 9, 21)
                .createTransformedShape(new RoundRectangle2D.Double(5.0, 17.0, 4.6, 9.5, 4.6, 4.6));
        hand.add(new Area(thumb));
        g.setColor(new Color(0xFFFFFFFF, true));
        g.fill(hand);
        g.setColor(new Color(0xFF202020, true));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(hand);
        g.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(15.7, 15.5, 15.7, 20.0));
        g.draw(new Line2D.Double(20.1, 16.0, 20.1, 21.0));
        g.draw(new Line2D.Double(24.5, 17.0, 24.5, 22.0));
        g.dispose();
        return pixels(image, size);
    }

    static int[] ibeam(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas(image, size);
        Area shape = new Area();
        shape.add(new Area(new RoundRectangle2D.Double(15.3, 8.0, 1.4, 16.0, 0.6, 0.6)));
        shape.add(new Area(new RoundRectangle2D.Double(12.3, 6.6, 7.4, 1.5, 0.6, 0.6)));
        shape.add(new Area(new RoundRectangle2D.Double(12.3, 23.9, 7.4, 1.5, 0.6, 0.6)));
        g.setColor(new Color(0xFFFFFFFF, true));
        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.fill(shape);
        g.setColor(new Color(0xFF111111, true));
        g.fill(shape);
        g.dispose();
        return pixels(image, size);
    }
}
