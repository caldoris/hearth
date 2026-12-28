package caldoris.hearth.social;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;

public final class ImageService {
    public static final class Prepared {
        private final String id;
        private final int width;
        private final int height;
        private final byte[] jpeg;

        public Prepared(String id, int width, int height, byte[] jpeg) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.jpeg = jpeg;
        }

        public String id() { return id; }

        public int width() { return width; }

        public int height() { return height; }

        public byte[] jpeg() { return jpeg; }

        public java.util.List<String> chunks() {
            java.util.List<String> pieces = new java.util.ArrayList<>();
            for (int start = 0; start < jpeg.length; start += CHUNK_BYTES) {
                pieces.add(Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(jpeg, start, Math.min(jpeg.length, start + CHUNK_BYTES))));
            }
            return pieces;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Prepared)) return false;
            Prepared that = (Prepared) o;
            return java.util.Objects.equals(id, that.id) && width == that.width && height == that.height && java.util.Objects.equals(jpeg, that.jpeg);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, width, height, jpeg });
        }

        @Override
        public String toString() {
            return "Prepared[" + "id=" + id + ", " + "width=" + width + ", " + "height=" + height + ", " + "jpeg=" + jpeg + "]";
        }
    }

    private static final int CHUNK_BYTES = 150_000;
    private static final int MAX_SIDE = 3840;
    private static final int MAX_TOTAL_BYTES = 6_000_000;

    private ImageService() {
    }

    public static Prepared prepare(Path file) throws IOException {
        BufferedImage source = ImageIO.read(file.toFile());
        if (source == null) {
            throw new IOException("That file isn't a picture I can read.");
        }
        byte[] original = java.nio.file.Files.readAllBytes(file);
        if (isSkin(original)) {
            String skinId = newId(file);
            ChatImageStore.store(skinId, original);
            return new Prepared(skinId, source.getWidth(), source.getHeight(), original);
        }
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));

        byte[] bytes = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            BufferedImage rgb = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, 0, 0, width, height, null);
            g.dispose();
            bytes = jpeg(rgb, attempt == 0 ? 0.95f : (attempt == 1 ? 0.9f : 0.85f));
            if (bytes.length <= MAX_TOTAL_BYTES) {
                break;
            }
            if (attempt >= 2) {
                width = Math.max(1, width * 4 / 5);
                height = Math.max(1, height * 4 / 5);
            }
        }
        if (bytes == null || bytes.length > MAX_TOTAL_BYTES) {
            throw new IOException("That picture is too big to send.");
        }
        String id = newId(file);
        ChatImageStore.store(id, bytes);
        return new Prepared(id, width, height, bytes);
    }

    private static String newId(Path file) {
        String name = file.getFileName().toString();
        if (name.length() > 48) {
            name = name.substring(0, 44) + name.substring(name.length() - 4);
        }
        return UUID.randomUUID() + "_" + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static String nameOf(String id) {
        if (id != null && id.length() > 37 && id.charAt(36) == '_') {
            try {
                return new String(java.util.Base64.getUrlDecoder().decode(id.substring(37)), java.nio.charset.StandardCharsets.UTF_8)
                        .replace('\u00a7', '_');
            } catch (IllegalArgumentException ignored) {
            }
        }
        return "Photo";
    }

    public static boolean isSkin(byte[] bytes) {
        if (bytes == null || bytes.length < 24 || (bytes[0] & 255) != 0x89 || bytes[1] != 'P' || bytes[2] != 'N' || bytes[3] != 'G') {
            return false;
        }
        java.nio.ByteBuffer header = java.nio.ByteBuffer.wrap(bytes, 16, 8);
        int width = header.getInt();
        int height = header.getInt();
        return width == 64 && (height == 64 || height == 32);
    }

    private static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try {
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), params);
            }
            return out.toByteArray();
        } finally {
            writer.dispose();
        }
    }
}
