package caldoris.hearth.backend;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import caldoris.hearth.identity.PlayerIdentity;

import java.io.IOException;
import java.net.URI;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;

public final class MinecraftLogin {
    private static final String MOJANG_JOIN_URL = "https://sessionserver.mojang.com/session/minecraft/join";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static class LoginVerificationException extends IOException {
        private final long retryDelayMillis;

        public LoginVerificationException(String message) {
            super(message);
            this.retryDelayMillis = 60_000L;
        }

        public LoginVerificationException(String message, Throwable cause) {
            super(message, cause);
            this.retryDelayMillis = 60_000L;
        }

        public LoginVerificationException(String message, long retryDelayMillis) {
            super(message);
            this.retryDelayMillis = retryDelayMillis;
        }

        public long retryDelayMillis() {
            return retryDelayMillis;
        }
    }

    private MinecraftLogin() {
    }

    public static String fetchFirebaseCustomToken(HttpClient http) throws IOException, InterruptedException {
        byte[] randomBytes = new byte[16];
        RANDOM.nextBytes(randomBytes);
        String serverId = Compat.hex(randomBytes);

        JsonObject join = new JsonObject();
        join.addProperty("accessToken", PlayerIdentity.accessToken());
        join.addProperty("selectedProfile", PlayerIdentity.localUuid().toString().replace("-", ""));
        join.addProperty("serverId", serverId);
        HttpResponse<String> joined = send(http, MOJANG_JOIN_URL, join);
        if (joined.statusCode() == 429) {
            throw new LoginVerificationException("Mojang is rate-limiting Minecraft logins from your connection right "
                    + "now (429). That clears by itself after a few minutes - it will retry automatically.", 5 * 60_000L);
        }
        if (joined.statusCode() / 100 != 2) {
            throw new LoginVerificationException("Mojang's session server didn't accept your Minecraft login ("
                    + joined.statusCode() + (joined.body() == null || Compat.isBlank(joined.body()) ? "" : ": " + shorten(joined.body()))
                    + "). Offline/cracked accounts can't use Hearth.");
        }

        JsonObject ask = new JsonObject();
        ask.addProperty("username", PlayerIdentity.localUsername());
        ask.addProperty("serverId", serverId);
        HttpResponse<String> answer = send(http, loginCheckUrl(), ask);
        if (answer.statusCode() / 100 != 2) {
            throw new LoginVerificationException("The Hearth login check refused or failed ("
                    + answer.statusCode() + "): " + shorten(answer.body()));
        }
        try {
            return Json.parse(answer.body()).getAsJsonObject().get("token").getAsString();
        } catch (RuntimeException e) {
            throw new LoginVerificationException("The login check answered with something unexpected.", e);
        }
    }

    private static String loginCheckUrl() {
        String url = FirebaseConfig.AUTH_SERVICE_URL.trim();
        String path = URI.create(url).getPath();
        if (path == null || path.isEmpty() || path.equals("/")) {
            return (url.endsWith("/") ? url.substring(0, url.length() - 1) : url) + "/api/login";
        }
        return url;
    }

    private static String shorten(String text) {
        return text == null ? "" : (text.length() > 700 ? text.substring(0, 700) + "..." : text);
    }

    private static HttpResponse<String> send(HttpClient http, String url, JsonObject body)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new LoginVerificationException("Couldn't reach " + URI.create(url).getHost() + ": " + e.getMessage(), e);
        }
    }
}
