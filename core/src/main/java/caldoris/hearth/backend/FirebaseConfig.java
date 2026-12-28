package caldoris.hearth.backend;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class FirebaseConfig {
    private static final Properties SETTINGS = load();

    public static final String API_KEY = SETTINGS.getProperty("apiKey", "PUT-YOUR-API-KEY");
    public static final String PROJECT_ID = SETTINGS.getProperty("projectId", "PUT-YOUR-PROJECT-ID");
    public static final String AUTH_SERVICE_URL = SETTINGS.getProperty("authServiceUrl", "PUT-YOUR-AUTH-SERVICE-URL");
    public static final String REALTIME_DB_URL = SETTINGS.getProperty("realtimeDbUrl", "PUT-YOUR-REALTIME-DB-URL");

    public static final String BAN_MESSAGE = "You've been banned from Hearth. If you think this was a mistake, contact the Hearth admins.";

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream in = FirebaseConfig.class.getResourceAsStream("/hearth-firebase.properties")) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException ignored) {
            properties.clear();
        }
        return properties;
    }

    public static boolean isConfigured() {
        return !API_KEY.startsWith("PUT-YOUR-") && !PROJECT_ID.startsWith("PUT-YOUR-")
                && !AUTH_SERVICE_URL.startsWith("PUT-YOUR-");
    }

    private FirebaseConfig() {
    }
}
