package caldoris.hearth.cape;

import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.SocialService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Capes {
    public static final String HEARTH = "Hearth";
    public static final String[] PROVIDERS = {"OptiFine", "LabyMod", "MinecraftCapes", "Cosmetica"};
    private static final long KEEP_MILLIS = 10L * 60L * 1000L;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int LABYMOD_PLACEHOLDER = -913957301;
    private static final Map<UUID, Entry> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "hearth-capes");
        thread.setDaemon(true);
        return thread;
    });
    private static Set<String> off;

    private Capes() {
    }

    private static final class Entry {
        volatile byte[] png;
        volatile long fetched;
        volatile boolean loading;
    }

    private static Path file(String name) {
        return Platform.get().configDir().resolve("hearth").resolve(name);
    }

    public static synchronized boolean enabled(String provider) {
        if (off == null) {
            off = new HashSet<>();
            try {
                if (Files.exists(file("capes-off.txt"))) {
                    off.addAll(Files.readAllLines(file("capes-off.txt"), StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                System.err.println("[Hearth] Couldn't read the cape settings: " + e);
            }
        }
        return !off.contains(provider);
    }

    public static synchronized void setEnabled(String provider, boolean on) {
        enabled(provider);
        if (on) {
            off.remove(provider);
        } else {
            off.add(provider);
        }
        try {
            Files.createDirectories(file("capes-off.txt").getParent());
            Files.write(file("capes-off.txt"), off, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the cape settings: " + e);
        }
        CACHE.clear();
    }

    public static UUID idOf(String name) throws IOException {
        byte[] reply = download("https://api.mojang.com/users/profiles/minecraft/" + name);
        if (reply == null) {
            return null;
        }
        String raw = new JsonParser().parse(new String(reply, StandardCharsets.UTF_8)).getAsJsonObject().get("id").getAsString();
        return UUID.fromString(raw.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
    }

    public static byte[] own() {
        try {
            return Files.exists(file("cape.png")) ? Files.readAllBytes(file("cape.png")) : null;
        } catch (IOException e) {
            return null;
        }
    }

    public static void saveDraft(byte[] png) throws IOException {
        Files.createDirectories(file("cape.png").getParent());
        Files.write(file("cape-draft.png"), png);
    }

    public static byte[] draft() {
        try {
            return Files.exists(file("cape-draft.png")) ? Files.readAllBytes(file("cape-draft.png")) : own();
        } catch (IOException e) {
            return null;
        }
    }

    public static void publish(UUID self, byte[] png) throws IOException, InterruptedException {
        SocialService.get().putCape(png == null ? null : Base64.getEncoder().encodeToString(png));
        if (png == null) {
            Files.deleteIfExists(file("cape.png"));
        } else {
            Files.createDirectories(file("cape.png").getParent());
            Files.write(file("cape.png"), png);
        }
        CACHE.remove(self);
    }

    public static byte[] get(UUID id, String name) {
        if (id == null || name == null || id.version() != 4) {
            return null;
        }
        Entry entry = CACHE.computeIfAbsent(id, key -> new Entry());
        if (!entry.loading && System.currentTimeMillis() - entry.fetched > KEEP_MILLIS) {
            entry.loading = true;
            WORKERS.execute(() -> {
                try {
                    entry.png = lookup(id, name);
                } finally {
                    entry.fetched = System.currentTimeMillis();
                    entry.loading = false;
                }
            });
        }
        return entry.png;
    }

    private static byte[] lookup(UUID id, String name) {
        byte[] found = enabled(HEARTH) ? fetch(HEARTH, id, name) : null;
        for (int i = 0; found == null && i < PROVIDERS.length; i++) {
            found = enabled(PROVIDERS[i]) ? fetch(PROVIDERS[i], id, name) : null;
        }
        return found;
    }

    public static Map<String, byte[]> found(UUID id, String name) {
        byte[][] results = new byte[PROVIDERS.length][];
        Thread[] searches = new Thread[PROVIDERS.length];
        for (int i = 0; i < PROVIDERS.length; i++) {
            int index = i;
            if (enabled(PROVIDERS[i])) {
                searches[i] = new Thread(() -> results[index] = fetch(PROVIDERS[index], id, name), "hearth-cape-search");
                searches[i].setDaemon(true);
                searches[i].start();
            }
        }
        Map<String, byte[]> capes = new LinkedHashMap<>();
        for (int i = 0; i < PROVIDERS.length; i++) {
            try {
                if (searches[i] != null) {
                    searches[i].join();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (results[i] != null) {
                capes.put(PROVIDERS[i], results[i]);
            }
        }
        return capes;
    }

    private static byte[] fetch(String provider, UUID id, String name) {
        try {
            return load(provider, id, name);
        } catch (IOException | RuntimeException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    public static byte[] load(String provider, UUID id, String name) throws IOException, InterruptedException {
        if (provider.equals(HEARTH)) {
            String stored = SocialService.get().getCape(id);
            return stored == null ? null : normalize(Base64.getDecoder().decode(stored), false);
        }
        if (provider.equals("OptiFine")) {
            return name.matches("[A-Za-z0-9_]{1,16}") ? normalize(download("http://s.optifine.net/capes/" + name + ".png"), true) : null;
        }
        if (provider.equals("LabyMod")) {
            byte[] bytes = download("https://items.laby.net/00e8db8c-79b2-4158-88a7-7c2aa17121b3/textures/" + id + ".png");
            return bytes == null || Arrays.hashCode(bytes) == LABYMOD_PLACEHOLDER ? null : normalize(bytes, false);
        }
        boolean minecraftCapes = provider.equals("MinecraftCapes");
        byte[] reply = download(minecraftCapes
                ? "https://api.minecraftcapes.net/profile/" + id.toString().replace("-", "")
                : "https://api.cloaks.gg/users/" + id + "/cape");
        if (reply == null) {
            return null;
        }
        JsonObject json = new JsonParser().parse(new String(reply, StandardCharsets.UTF_8)).getAsJsonObject();
        if (minecraftCapes) {
            String url = text(json, "cape_url");
            if (url != null) {
                return normalize(download(url), false);
            }
            JsonElement textures = json.get("textures");
            String inline = textures != null && textures.isJsonObject() ? text(textures.getAsJsonObject(), "cape") : null;
            return inline == null ? null : normalize(Base64.getDecoder().decode(inline), false);
        }
        JsonElement cloak = json.get("cloak");
        String url = cloak != null && cloak.isJsonObject() ? text(cloak.getAsJsonObject(), "texture") : null;
        return url == null ? null : normalize(download(url), false);
    }

    private static String text(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    static byte[] download(String address) throws IOException {
        if (address.startsWith("data:")) {
            return Base64.getDecoder().decode(address.substring(address.indexOf(',') + 1));
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("User-Agent", "Hearth/1.2");
        try {
            int code = connection.getResponseCode();
            if (code == 404 || code == 204) {
                return null;
            }
            if (code != 200) {
                throw new IOException("error " + code);
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                    out.write(buffer, 0, read);
                    if (out.size() > MAX_BYTES) {
                        return null;
                    }
                }
                return out.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    public static byte[] normalize(byte[] bytes, boolean optifine) throws IOException {
        if (bytes == null) {
            return null;
        }
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(bytes));
        if (source == null || source.getWidth() > 2048 || source.getWidth() < 22) {
            return null;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        int scale;
        if (optifine && width % 46 == 0) {
            scale = width / 46;
            height = Math.min(height, 22 * scale);
        } else {
            scale = Math.max(1, width / 64);
            height = Math.min(height, 32 * scale);
        }
        BufferedImage canvas = new BufferedImage(64 * scale, 32 * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D paint = canvas.createGraphics();
        paint.drawImage(source.getSubimage(0, 0, Math.min(width, 64 * scale), height), 0, 0, null);
        paint.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(canvas, "png", out);
        return out.toByteArray();
    }
}
