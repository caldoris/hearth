package caldoris.hearth.platform;

import caldoris.hearth.social.UserSettings;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

public abstract class Platform {
    private static volatile Platform instance;

    public static void install(Platform platform) {
        instance = platform;
    }

    public static Platform get() {
        Platform p = instance;
        if (p == null) {
            throw new IllegalStateException("Hearth platform not installed yet");
        }
        return p;
    }

    public abstract Path configDir();

    public abstract boolean isLoggedIn();

    public abstract UUID userUuid();

    public abstract String username();

    public abstract String accessToken();

    public abstract void runOnClientThread(Runnable task);

    public abstract boolean isWindowActive();

    public abstract boolean inWorld();

    public abstract void chatLine(String legacyFormattedText);

    public void chatPieces(java.util.List<ChatPiece> pieces) {
        StringBuilder text = new StringBuilder();
        for (ChatPiece piece : pieces) {
            text.append(piece.text);
        }
        chatLine(text.toString());
    }

    public void openHearth(String kind, String arg) {
    }

    public abstract void toast(String title, String body);

    public abstract void playSound(UserSettings.Sound sound, float pitch, float volume);

    public void picturesCleared() {
    }

    public abstract List<String> hostedModEntries();

    public abstract List<String> missingMods(List<String> hostEntries);

    public boolean hasModHider() {
        return false;
    }

    public void applyHiding() {
    }
}
