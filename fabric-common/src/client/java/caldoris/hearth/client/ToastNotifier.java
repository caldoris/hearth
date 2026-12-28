package caldoris.hearth.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

public final class ToastNotifier {
    private ToastNotifier() {
    }

    public static void tryShow(String title, String description) {
        try {
            Minecraft.getInstance().submit(() -> {
                try {
                    Minecraft.getInstance().gui.toastManager().addToast(
                            new SystemToast(SystemToast.SystemToastId.WORLD_BACKUP,
                                    Component.literal(title), Component.literal(description)));
                } catch (Throwable t) {
                    System.err.println("[Hearth] Couldn't show a toast: " + t);
                }
            });
        } catch (Throwable t) {
            System.err.println("[Hearth] Couldn't show a toast: " + t);
        }
    }
}
