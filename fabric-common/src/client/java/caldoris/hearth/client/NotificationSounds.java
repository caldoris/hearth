package caldoris.hearth.client;

import caldoris.hearth.social.UserSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

public final class NotificationSounds {
    private NotificationSounds() {
    }

    public static void play(UserSettings.Sound sound) {
        play(sound, 1.0F, 1.0F);
    }

    public static void play(UserSettings.Sound sound, float pitch, float volume) {
        if (sound == null || sound.path() == null || volume <= 0.0F) {
            return;
        }
        Minecraft.getInstance().execute(() -> {
            try {
                SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("minecraft", sound.path()));
                for (float left = Math.min(volume, 3.0F); left > 0.01F; left -= 1.0F) {
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, Math.min(1.0F, left)));
                }
            } catch (Throwable t) {
                System.err.println("[Hearth] Couldn't play a notification sound: " + t);
            }
        });
    }
}
