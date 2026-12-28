package caldoris.hearth.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class ToastOverlay {
    private static final long LIFETIME_MILLIS = 5000L;
    private static final int MAX_SHOWN = 4;
    private static final int WIDTH = 170;
    private static final List<Toast> TOASTS = new ArrayList<Toast>();

    private static final class Toast {
        final String title;
        final String body;
        final long createdAt = System.currentTimeMillis();

        Toast(String title, String body) {
            this.title = title;
            this.body = body;
        }
    }

    public static void show(String title, String body) {
        synchronized (TOASTS) {
            TOASTS.add(new Toast(title == null ? "" : title, body == null ? "" : body));
            while (TOASTS.size() > 12) {
                TOASTS.remove(0);
            }
        }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        List<Toast> visible = new ArrayList<Toast>();
        long now = System.currentTimeMillis();
        synchronized (TOASTS) {
            Iterator<Toast> it = TOASTS.iterator();
            while (it.hasNext()) {
                if (now - it.next().createdAt > LIFETIME_MILLIS) {
                    it.remove();
                }
            }
            for (int i = 0; i < TOASTS.size() && visible.size() < MAX_SHOWN; i++) {
                visible.add(TOASTS.get(i));
            }
        }
        if (visible.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc.fontRendererObj;
        ScaledResolution resolution = new ScaledResolution(mc);
        int x = resolution.getScaledWidth() - WIDTH - 4;
        int y = 4;
        for (Toast toast : visible) {
            List<String> lines = font.listFormattedStringToWidth(toast.body, WIDTH - 12);
            int shownLines = Math.min(lines.size(), 3);
            int height = 8 + 10 + shownLines * 9 + 4;
            Gui.drawRect(x - 1, y - 1, x + WIDTH + 1, y + height + 1, 0xFF3A8EEA);
            Gui.drawRect(x, y, x + WIDTH, y + height, 0xEE202428);
            font.drawStringWithShadow("\u00a7l" + toast.title, x + 6, y + 6, 0xFFFFFF);
            for (int i = 0; i < shownLines; i++) {
                font.drawStringWithShadow(lines.get(i), x + 6, y + 18 + i * 9, 0xBBBBBB);
            }
            y += height + 4;
        }
    }
}
