package caldoris.hearth.skin;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import caldoris.hearth.identity.PlayerIdentity;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Locale;

public final class SkinUploader {
    private static final String SKIN_API_URL = "https://api.minecraftservices.com/minecraft/profile/skins";
    private static final long MAX_FILE_BYTES = 1024 * 1024;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Model {
        CLASSIC("classic", "Classic (wide arms)"),
        SLIM("slim", "Slim (thin arms)");

        private final String apiName;
        private final String label;

        Model(String apiName, String label) {
            this.apiName = apiName;
            this.label = label;
        }

        public String label() {
            return label;
        }

        public String apiName() {
            return apiName;
        }

        public static Model fromApiName(String name) {
            return "slim".equalsIgnoreCase(name) ? SLIM : CLASSIC;
        }

        public Model other() {
            return this == CLASSIC ? SLIM : CLASSIC;
        }
    }

    public static final class ValidSkin {
        private final Path path;
        private final byte[] bytes;
        private final int width;
        private final int height;

        public ValidSkin(Path path, byte[] bytes, int width, int height) {
            this.path = path;
            this.bytes = bytes;
            this.width = width;
            this.height = height;
        }

        public Path path() { return path; }

        public byte[] bytes() { return bytes; }

        public int width() { return width; }

        public int height() { return height; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ValidSkin)) return false;
            ValidSkin that = (ValidSkin) o;
            return java.util.Objects.equals(path, that.path) && java.util.Objects.equals(bytes, that.bytes) && width == that.width && height == that.height;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { path, bytes, width, height });
        }

        @Override
        public String toString() {
            return "ValidSkin[" + "path=" + path + ", " + "bytes=" + bytes + ", " + "width=" + width + ", " + "height=" + height + "]";
        }
    }

    public static final class UploadOutcome {
        private final boolean confirmed;
        private final String skinUrl;
        private final String variant;

        public UploadOutcome(boolean confirmed, String skinUrl, String variant) {
            this.confirmed = confirmed;
            this.skinUrl = skinUrl;
            this.variant = variant;
        }

        public boolean confirmed() { return confirmed; }

        public String skinUrl() { return skinUrl; }

        public String variant() { return variant; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UploadOutcome)) return false;
            UploadOutcome that = (UploadOutcome) o;
            return confirmed == that.confirmed && java.util.Objects.equals(skinUrl, that.skinUrl) && java.util.Objects.equals(variant, that.variant);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { confirmed, skinUrl, variant });
        }

        @Override
        public String toString() {
            return "UploadOutcome[" + "confirmed=" + confirmed + ", " + "skinUrl=" + skinUrl + ", " + "variant=" + variant + "]";
        }
    }

    public static class SkinProblemException extends Exception {
        public SkinProblemException(String message) {
            super(message);
        }
    }

    public static class UploadException extends Exception {
        public UploadException(String message) {
            super(message);
        }

        public UploadException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private SkinUploader() {
    }

    public static ValidSkin validate(Path path) throws SkinProblemException {
        if (path == null || !Files.isRegularFile(path)) {
            throw new SkinProblemException("That isn't a file.");
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".png")) {
            throw new SkinProblemException("Skins have to be .png files.");
        }
        byte[] bytes;
        try {
            if (Files.size(path) > MAX_FILE_BYTES) {
                throw new SkinProblemException("That file is far too big to be a skin.");
            }
            bytes = Files.readAllBytes(path);
        } catch (IOException e) {
            throw new SkinProblemException("Couldn't read that file: " + e.getMessage());
        }
        if (bytes.length < PNG_SIGNATURE.length) {
            throw new SkinProblemException("That doesn't look like a PNG image.");
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (bytes[i] != PNG_SIGNATURE[i]) {
                throw new SkinProblemException("That doesn't look like a PNG image (the name says .png, the contents don't).");
            }
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            image = null;
        }
        if (image == null) {
            throw new SkinProblemException("That PNG is damaged or can't be read.");
        }
        int width = image.getWidth();
        int height = image.getHeight();
        boolean standardSize = width == 64 && (height == 64 || height == 32);
        if (!standardSize) {
            throw new SkinProblemException("Skins must be 64x64 pixels (older 64x32 works too). This one is "
                    + width + "x" + height + ".");
        }
        return new ValidSkin(path, bytes, width, height);
    }

    public static UploadOutcome upload(ValidSkin skin, Model model) throws UploadException {
        String token;
        try {
            token = PlayerIdentity.accessToken();
        } catch (RuntimeException e) {
            throw new UploadException("You're not logged in to Minecraft, so a skin can't be uploaded.", e);
        }

        byte[] randomBytes = new byte[12];
        RANDOM.nextBytes(randomBytes);
        String boundary = "----Hearth" + Compat.hex(randomBytes);
        byte[] body = multipartBody(boundary, model.apiName, skin.bytes());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(SKIN_API_URL))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        HttpResponse<String> response;
        try {
            response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UploadException("The upload was interrupted.", e);
        } catch (IOException e) {
            throw new UploadException("Couldn't reach Mojang to upload the skin (" + e.getMessage()
                    + "). Check your internet connection.", e);
        }

        int status = response.statusCode();
        if (status / 100 != 2) {
            throw new UploadException(explain(status, response.body()));
        }

        UploadOutcome outcome = readActiveSkin(response.body());
        if (outcome == null) {
            outcome = fetchCurrentSkin(token);
        }
        return outcome != null ? outcome : new UploadOutcome(false, null, null);
    }

    static UploadOutcome readActiveSkin(String profileJson) {
        try {
            JsonObject root = Json.parse(profileJson).getAsJsonObject();
            JsonArray skins = root.getAsJsonArray("skins");
            if (skins == null) {
                return null;
            }
            for (JsonElement element : skins) {
                JsonObject skin = element.getAsJsonObject();
                String state = skin.has("state") ? skin.get("state").getAsString() : "";
                if ("ACTIVE".equalsIgnoreCase(state) && skin.has("url")) {
                    String variant = skin.has("variant") ? skin.get("variant").getAsString() : "";
                    return new UploadOutcome(true, skin.get("url").getAsString(), variant);
                }
            }
        } catch (RuntimeException e) {
        }
        return null;
    }

    public static UploadOutcome fetchActiveSkin() {
        try {
            return fetchCurrentSkin(PlayerIdentity.accessToken());
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String textureId(String skinUrl) {
        if (skinUrl == null || Compat.isBlank(skinUrl)) {
            return null;
        }
        int slash = skinUrl.lastIndexOf('/');
        return slash >= 0 ? skinUrl.substring(slash + 1) : skinUrl;
    }

    private static UploadOutcome fetchCurrentSkin(String token) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.minecraftservices.com/minecraft/profile"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() / 100 == 2 ? readActiveSkin(response.body()) : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String explain(int status, String body) {
        switch (status) {
            case 400: return "Mojang rejected that skin file" + detail(body) + ".";
            case 401: return "Mojang didn't accept your Minecraft login (it may have expired). "
                    + "Restart Minecraft or your launcher and try again.";
            case 403: return "Mojang says this account can't change its skin right now" + detail(body) + ".";
            case 429: return "You've changed skins too often - Mojang makes you wait a few minutes. Try again later.";
            default: return "Mojang answered with an error (" + status + ")" + detail(body) + ".";
        }
    }

    private static String detail(String body) {
        if (body == null || Compat.isBlank(body)) {
            return "";
        }
        String trimmed = Compat.strip(body).replaceAll("\\s+", " ");
        return " (" + (trimmed.length() > 120 ? trimmed.substring(0, 120) + "..." : trimmed) + ")";
    }

    private static byte[] multipartBody(String boundary, String variant, byte[] png) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(png.length + 512);
        writeAscii(out, "--" + boundary + "\r\n");
        writeAscii(out, "Content-Disposition: form-data; name=\"variant\"\r\n\r\n");
        writeAscii(out, variant + "\r\n");
        writeAscii(out, "--" + boundary + "\r\n");
        writeAscii(out, "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n");
        writeAscii(out, "Content-Type: image/png\r\n\r\n");
        out.write(png, 0, png.length);
        writeAscii(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) {
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        out.write(ascii, 0, ascii.length);
    }
}
