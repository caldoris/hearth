package caldoris.hearth.client;

import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.UserSettings;

public final class NotificationSounds {
    private NotificationSounds() {
    }

    public static void play(UserSettings.Sound sound) {
        play(sound, 1.0F, 1.0F);
    }

    public static void play(UserSettings.Sound sound, float pitch, float volume) {
        Platform.get().playSound(sound, pitch, volume);
    }
}
