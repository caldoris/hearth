package caldoris.hearth.client;

import caldoris.hearth.forge.ToastOverlay;

public final class ToastNotifier {
    private ToastNotifier() {
    }

    public static void tryShow(String title, String body) {
        ToastOverlay.show(title, body);
    }
}
