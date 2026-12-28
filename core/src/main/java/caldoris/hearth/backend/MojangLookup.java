package caldoris.hearth.backend;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MojangLookup {
    public static final class Profile {
        private final UUID uuid;
        private final String name;

        public Profile(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Profile)) return false;
            Profile that = (Profile) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name });
        }

        @Override
        public String toString() {
            return "Profile[" + "uuid=" + uuid + ", " + "name=" + name + "]";
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Map<String, Profile> CACHE = new ConcurrentHashMap<>();

    private MojangLookup() {
    }

    public static Profile find(String username) throws IOException, InterruptedException {
        String key = username.toLowerCase(Locale.ROOT).trim();
        if (key.isEmpty() || !key.matches("[a-z0-9_]{1,16}")) {
            return null;
        }
        Profile cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(
                        URI.create("https://api.mojang.com/users/profiles/minecraft/" + Compat.urlEncode(key)))
                .timeout(Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 204 || response.statusCode() == 404) {
            return null;
        }
        if (response.statusCode() != 200) {
            throw new IOException("Couldn't look that player up right now.");
        }
        JsonObject json = Json.parse(response.body()).getAsJsonObject();
        String id = json.get("id").getAsString();
        UUID uuid = UUID.fromString(id.replaceFirst("(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5"));
        Profile profile = new Profile(uuid, json.get("name").getAsString());
        CACHE.put(key, profile);
        return profile;
    }
}
