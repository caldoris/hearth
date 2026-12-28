package caldoris.hearth.social;

import caldoris.hearth.platform.Platform;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

public final class ChatImageStore {
    private ChatImageStore() {
    }

    private static Path dir() {
        return Platform.get().configDir().resolve("hearth").resolve("images");
    }

    public static Path path(String id) {
        return file(id);
    }

    private static Path file(String id) {
        return dir().resolve(id.replaceAll("[^A-Za-z0-9_-]", "_") + ".jpg");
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
            Files.createDirectories(dir());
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
            Path dir = dir();
            Files.createDirectories(dir);
            Path part = dir.resolve(file(id).getFileName() + ".part" + index);
            Files.write(part, Base64.getDecoder().decode(base64));
            for (int i = 0; i < count; i++) {
                if (!Files.exists(dir.resolve(file(id).getFileName() + ".part" + i))) {
                    return;
                }
            }
            ByteArrayOutputStream joined = new ByteArrayOutputStream();
            for (int i = 0; i < count; i++) {
                Path piece = dir.resolve(file(id).getFileName() + ".part" + i);
                joined.write(Files.readAllBytes(piece));
                Files.deleteIfExists(piece);
            }
            Files.write(file(id), joined.toByteArray());
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't keep a picture piece: " + e);
        } catch (IllegalArgumentException e) {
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

    public static void clearAll() {
        Platform.get().picturesCleared();
        try {
            DirectoryStream<Path> files = Files.newDirectoryStream(dir());
            try {
                for (Path path : files) {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                }
            } finally {
                files.close();
            }
        } catch (IOException ignored) {
        }
    }
}
