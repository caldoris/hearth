package caldoris.hearth.skin.editor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class SkinDoc {
    public final int[] pixels = new int[64 * 64];
    public int[] capePixels;
    public boolean slim;
    public String name;
    public String libraryId;

    public SkinDoc(String name, boolean slim) {
        this.name = name;
        this.slim = slim;
    }

    public static SkinDoc fromPng(byte[] png, String name, boolean slim) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null || image.getWidth() != 64 || (image.getHeight() != 64 && image.getHeight() != 32)) {
            throw new IOException("Skins must be 64x64 pixels (older 64x32 works too).");
        }
        SkinDoc doc = new SkinDoc(name, slim);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < 64; x++) {
                doc.pixels[y * 64 + x] = image.getRGB(x, y);
            }
        }
        if (image.getHeight() == 32) {
            int[][] copies = {{4, 16, 20, 48, 4, 4}, {8, 16, 24, 48, 4, 4}, {0, 20, 24, 52, 4, 12}, {4, 20, 20, 52, 4, 12},
                    {8, 20, 16, 52, 4, 12}, {12, 20, 28, 52, 4, 12}, {44, 16, 36, 48, 4, 4}, {48, 16, 40, 48, 4, 4},
                    {40, 20, 40, 52, 4, 12}, {44, 20, 36, 52, 4, 12}, {48, 20, 32, 52, 4, 12}, {52, 20, 44, 52, 4, 12}};
            for (int[] c : copies) {
                for (int y = 0; y < c[5]; y++) {
                    for (int x = 0; x < c[4]; x++) {
                        doc.pixels[(c[3] + y) * 64 + c[2] + (c[4] - 1 - x)] = doc.pixels[(c[1] + y) * 64 + c[0] + x];
                    }
                }
            }
        }
        return doc;
    }

    public static SkinDoc blank(String name, boolean slim) {
        try {
            SkinDoc doc = fromPng(java.util.Base64.getDecoder().decode(DefaultSkin.PNG_BASE64), name, slim);
            doc.slim = slim;
            return doc;
        } catch (IOException | RuntimeException e) {
            return new SkinDoc(name, slim);
        }
    }

    public byte[] toPngOpaqueBase() throws IOException {
        int[] copy = pixels.clone();
        for (PlayerGeometry.Box box : PlayerGeometry.boxes(slim)) {
            if (box.outer()) {
                continue;
            }
            for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                int[] r = box.rect(face);
                for (int y = r[1]; y < r[1] + r[3]; y++) {
                    for (int x = r[0]; x < r[0] + r[2]; x++) {
                        if ((copy[y * 64 + x] >>> 24) < 255) {
                            copy[y * 64 + x] = 0xFF000000;
                        }
                    }
                }
            }
        }
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 64, 64, copy, 0, 64);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    public byte[] toPng() throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 64, 64, pixels, 0, 64);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    public void setCapePng(byte[] png) throws java.io.IOException {
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (image == null) {
            throw new java.io.IOException("Not a picture");
        }
        int[] out = new int[64 * 32];
        int w = image.getWidth();
        int h = image.getHeight();
        boolean legacy = w == 22 && h == 17;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int sx = legacy ? x : x * w / 64;
                int sy = legacy ? y : y * h / 32;
                out[y * 64 + x] = sx < w && sy < h ? image.getRGB(sx, sy) : 0;
            }
        }
        capePixels = out;
    }

    public int[] capeSheet() {
        if (capePixels == null) {
            return null;
        }
        int[] sheet = new int[64 * 64];
        System.arraycopy(capePixels, 0, sheet, 0, 64 * 32);
        for (int y = 1; y < 17; y++) {
            for (int x = 0; x < 10; x++) {
                sheet[y * 64 + 12 + x] = capePixels[y * 64 + 1 + x];
                sheet[y * 64 + 1 + x] = capePixels[y * 64 + 12 + x];
            }
        }
        return sheet;
    }
}
