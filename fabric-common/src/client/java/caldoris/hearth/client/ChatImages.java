package caldoris.hearth.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class ChatImages {
    private static final Path DIR = FabricLoader.getInstance().getConfigDir()
            .resolve("hearth").resolve("images");
    private static final Map<String, GuiImages.Tex> TEXTURES = new HashMap<>();
    private static final Set<String> LOADING = new HashSet<>();
    private static final Set<String> FAILED = new HashSet<>();

    private ChatImages() {
    }

    public static Path path(String id) {
        return file(id);
    }

    private static Path file(String id) {
        return DIR.resolve(id.replaceAll("[^A-Za-z0-9_-]", "_") + ".jpg");
    }

    public static void storeBase64(String id, String base64) {
        if (id == null || base64 == null) {
            return;
        }
        try {
            store(id, Base64.getDecoder().decode(base64));
        } catch (IllegalArgumentException e) {
            System.err.println("[Hearth] A picture in a message was damaged: " + e);
        }
    }

    public static void store(String id, byte[] bytes) {
        try {
            Files.createDirectories(DIR);
            Files.write(file(id), bytes);
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save a chat picture: " + e);
        }
    }

    public static boolean exists(String id) {
        return id != null && Files.exists(file(id));
    }

    public static synchronized void storeChunk(String id, int index, int count, String base64) {
        if (id == null || base64 == null || count <= 0 || index < 0 || index >= count || exists(id)) {
            return;
        }
        try {
            Files.createDirectories(DIR);
            Path part = DIR.resolve(file(id).getFileName() + ".part" + index);
            Files.write(part, Base64.getDecoder().decode(base64));
            for (int i = 0; i < count; i++) {
                if (!Files.exists(DIR.resolve(file(id).getFileName() + ".part" + i))) {
                    return;
                }
            }
            java.io.ByteArrayOutputStream joined = new java.io.ByteArrayOutputStream();
            for (int i = 0; i < count; i++) {
                Path piece = DIR.resolve(file(id).getFileName() + ".part" + i);
                joined.write(Files.readAllBytes(piece));
                Files.deleteIfExists(piece);
            }
            Files.write(file(id), joined.toByteArray());
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[Hearth] Couldn't keep a picture piece: " + e);
        }
    }

    public static byte[] read(String id) {
        try {
            Path path = file(id);
            return Files.exists(path) ? Files.readAllBytes(path) : null;
        } catch (IOException e) {
            return null;
        }
    }

    public static GuiImages.Tex fileThumbnail(Path file) {
        int maxW = GuiImages.pixels(80);
        int maxH = GuiImages.pixels(48);
        String key = "file:" + file + "@" + maxW + "x" + maxH;
        synchronized (TEXTURES) {
            GuiImages.Tex ready = TEXTURES.get(key);
            if (ready != null || FAILED.contains(key) || !LOADING.add(key)) {
                return ready;
            }
        }
        Thread thread = new Thread(() -> {
            byte[] png = null;
            int w = maxW;
            int h = maxH;
            try {
                java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(file.toFile());
                if (image != null) {
                    double scale = Math.min(maxW / (double) image.getWidth(), maxH / (double) image.getHeight());
                    w = Math.max(1, (int) Math.round(image.getWidth() * scale));
                    h = Math.max(1, (int) Math.round(image.getHeight() * scale));
                    png = GuiImages.scaledPng(image, w, h);
                }
            } catch (IOException | RuntimeException e) {
            }
            byte[] finalPng = png;
            int finalW = w;
            int finalH = h;
            Minecraft.getInstance().execute(() -> {
                GuiImages.Tex tex = finalPng == null ? null : GuiImages.register(finalPng, finalW, finalH);
                synchronized (TEXTURES) {
                    LOADING.remove(key);
                    if (tex == null) {
                        FAILED.add(key);
                    } else {
                        TEXTURES.put(key, tex);
                    }
                }
            });
        }, "hearth-attachment-preview");
        thread.setDaemon(true);
        thread.start();
        return null;
    }

    public static void releaseTextures() {
        synchronized (TEXTURES) {
            for (GuiImages.Tex tex : TEXTURES.values()) {
                GuiImages.release(tex);
            }
            TEXTURES.clear();
            FAILED.clear();
        }
    }

    public static void clearAll() {
        releaseTextures();
        caldoris.hearth.social.ChatImageStore.clearAll();
    }

    public static GuiImages.Tex texture(String id, int guiW, int guiH) {
        if (!exists(id)) {
            return null;
        }
        int w = GuiImages.pixels(guiW);
        int h = GuiImages.pixels(guiH);
        String key = id + "@" + w + "x" + h;
        synchronized (TEXTURES) {
            GuiImages.Tex ready = TEXTURES.get(key);
            if (ready != null || FAILED.contains(key) || !LOADING.add(key)) {
                return ready;
            }
        }
        Thread thread = new Thread(() -> {
            byte[] png = null;
            try {
                byte[] source = read(id);
                if (source != null) {
                    png = GuiImages.scaledPng(source, w, h);
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[Hearth] Couldn't prepare a chat picture: " + e);
            }
            byte[] finalPng = png;
            Minecraft.getInstance().execute(() -> {
                GuiImages.Tex tex = finalPng == null ? null : GuiImages.register(finalPng, w, h);
                synchronized (TEXTURES) {
                    LOADING.remove(key);
                    if (tex == null) {
                        FAILED.add(key);
                    } else {
                        TEXTURES.put(key, tex);
                    }
                }
            });
        }, "hearth-chat-picture");
        thread.setDaemon(true);
        thread.start();
        return null;
    }
}
