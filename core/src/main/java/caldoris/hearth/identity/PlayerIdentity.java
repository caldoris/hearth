package caldoris.hearth.identity;

import caldoris.hearth.platform.Platform;

import java.util.UUID;

public final class PlayerIdentity {
    private PlayerIdentity() {
    }

    public static UUID localUuid() {
        if (!Platform.get().isLoggedIn()) {
            throw new IllegalStateException("No logged-in user yet");
        }
        return Platform.get().userUuid();
    }

    public static String localUsername() {
        return Platform.get().isLoggedIn() ? Platform.get().username() : "Unknown";
    }

    public static String accessToken() {
        if (!Platform.get().isLoggedIn()) {
            throw new IllegalStateException("No logged-in user yet");
        }
        return Platform.get().accessToken();
    }

    public static boolean isReady() {
        return Platform.get().isLoggedIn();
    }
}
