package caldoris.hearth.skin;

import caldoris.hearth.util.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import caldoris.hearth.identity.PlayerIdentity;

import java.io.IOException;
import java.net.URI;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class CapeService {
    private static final String PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";
    private static final String ACTIVE_CAPE_URL = "https://api.minecraftservices.com/minecraft/profile/capes/active";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private CapeService() {
    }

    public static final class OwnedCape {
        private final String id;
        private final String name;
        private final boolean active;
        private final byte[] png;

        public OwnedCape(String id, String name, boolean active, byte[] png) {
            this.id = id;
            this.name = name;
            this.active = active;
            this.png = png;
        }

        public String id() { return id; }

        public String name() { return name; }

        public boolean active() { return active; }

        public byte[] png() { return png; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof OwnedCape)) return false;
            OwnedCape that = (OwnedCape) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(name, that.name) && active == that.active && java.util.Objects.equals(png, that.png);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, name, active, png });
        }

        @Override
        public String toString() {
            return "OwnedCape[" + "id=" + id + ", " + "name=" + name + ", " + "active=" + active + ", " + "png=" + png + "]";
        }
    }

    public static final class Wardrobe {
        private final byte[] skinPng;
        private final boolean slim;
        private final List<OwnedCape> capes;

        public Wardrobe(byte[] skinPng, boolean slim, List<OwnedCape> capes) {
            this.skinPng = skinPng;
            this.slim = slim;
            this.capes = capes;
        }

        public byte[] skinPng() { return skinPng; }

        public boolean slim() { return slim; }

        public List<OwnedCape> capes() { return capes; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Wardrobe)) return false;
            Wardrobe that = (Wardrobe) o;
            return java.util.Objects.equals(skinPng, that.skinPng) && slim == that.slim && java.util.Objects.equals(capes, that.capes);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { skinPng, slim, capes });
        }

        @Override
        public String toString() {
            return "Wardrobe[" + "skinPng=" + skinPng + ", " + "slim=" + slim + ", " + "capes=" + capes + "]";
        }
    }

    public static final class CurrentSkin {
        private final byte[] png;
        private final boolean slim;
        private final String url;

        public CurrentSkin(byte[] png, boolean slim, String url) {
            this.png = png;
            this.slim = slim;
            this.url = url;
        }

        public byte[] png() { return png; }

        public boolean slim() { return slim; }

        public String url() { return url; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CurrentSkin)) return false;
            CurrentSkin that = (CurrentSkin) o;
            return java.util.Objects.equals(png, that.png) && slim == that.slim && java.util.Objects.equals(url, that.url);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { png, slim, url });
        }

        @Override
        public String toString() {
            return "CurrentSkin[" + "png=" + png + ", " + "slim=" + slim + ", " + "url=" + url + "]";
        }
    }

    public static class CapeException extends Exception {
        public CapeException(String message) {
            super(message);
        }
    }

    public static Wardrobe load() throws CapeException {
        String token = token();
        String body = send(HttpRequest.newBuilder()
                .uri(URI.create(PROFILE_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        byte[] skinPng = null;
        boolean slim = false;
        List<OwnedCape> capes = new ArrayList<>();
        try {
            JsonObject root = Json.parse(body).getAsJsonObject();

            JsonArray skins = root.getAsJsonArray("skins");
            if (skins != null) {
                for (JsonElement element : skins) {
                    JsonObject skin = element.getAsJsonObject();
                    if (isActive(skin) && skin.has("url")) {
                        slim = skin.has("variant") && "SLIM".equalsIgnoreCase(skin.get("variant").getAsString());
                        skinPng = download(skin.get("url").getAsString());
                        break;
                    }
                }
            }

            JsonArray capeArray = root.getAsJsonArray("capes");
            if (capeArray != null) {
                for (JsonElement element : capeArray) {
                    JsonObject cape = element.getAsJsonObject();
                    if (!cape.has("id") || !cape.has("url")) {
                        continue;
                    }
                    byte[] png = download(cape.get("url").getAsString());
                    if (png == null) {
                        continue;
                    }
                    String alias = cape.has("alias") ? cape.get("alias").getAsString() : "Cape";
                    capes.add(new OwnedCape(cape.get("id").getAsString(), alias, isActive(cape), png));
                }
            }
        } catch (RuntimeException e) {
            throw new CapeException("Mojang's answer wasn't in the shape I expected.");
        }
        boolean wearingACape = capes.stream().anyMatch(OwnedCape::active);
        capes.add(0, new OwnedCape("", "No Cape", !wearingACape, null));
        return new Wardrobe(skinPng, slim, capes);
    }

    public static CurrentSkin currentSkin() throws CapeException {
        String token = token();
        String body = send(HttpRequest.newBuilder()
                .uri(URI.create(PROFILE_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());
        try {
            JsonArray skins = Json.parse(body).getAsJsonObject().getAsJsonArray("skins");
            if (skins == null) {
                return null;
            }
            for (JsonElement element : skins) {
                JsonObject skin = element.getAsJsonObject();
                if (isActive(skin) && skin.has("url")) {
                    String url = skin.get("url").getAsString();
                    byte[] png = download(url);
                    boolean slim = skin.has("variant") && "SLIM".equalsIgnoreCase(skin.get("variant").getAsString());
                    return png == null ? null : new CurrentSkin(png, slim, url);
                }
            }
        } catch (RuntimeException e) {
            throw new CapeException("Mojang's answer wasn't in the shape I expected.");
        }
        return null;
    }

    public static void apply(String capeId) throws CapeException {
        String token = token();
        JsonObject payload = new JsonObject();
        payload.addProperty("capeId", capeId);
        send(HttpRequest.newBuilder()
                .uri(URI.create(ACTIVE_CAPE_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build());
    }

    public static void hide() throws CapeException {
        String token = token();
        send(HttpRequest.newBuilder()
                .uri(URI.create(ACTIVE_CAPE_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .DELETE()
                .build());
    }

    private static boolean isActive(JsonObject entry) {
        return entry.has("state") && "ACTIVE".equalsIgnoreCase(entry.get("state").getAsString());
    }

    private static String token() throws CapeException {
        try {
            return PlayerIdentity.accessToken();
        } catch (RuntimeException e) {
            throw new CapeException("Couldn't read your Minecraft login. Restart Minecraft or your launcher and try again.");
        }
    }

    private static String send(HttpRequest request) throws CapeException {
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status / 100 == 2) {
                return response.body();
            }
            String reason;
            switch (status) {
                case 401: reason = "Mojang didn't accept your Minecraft login (it may have expired). "
                        + "Restart Minecraft or your launcher and try again."; break;
                case 403: reason = "Mojang says this account can't change its cape right now."; break;
                case 429: reason = "Too many requests - wait a minute and try again."; break;
                default: reason = "Mojang answered with an error (" + status + ")."; break;
            }
            throw new CapeException(reason);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CapeException("Interrupted.");
        } catch (IOException e) {
            throw new CapeException("Couldn't reach Mojang. Check your connection and try again.");
        }
    }

    private static byte[] download(String url) {
        try {
            String secure = url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
            HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder()
                    .uri(URI.create(secure))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofByteArray());
            return response.statusCode() / 100 == 2 ? response.body() : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
