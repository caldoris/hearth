package caldoris.hearth.client;

import caldoris.hearth.client.screen.ChatTabsScreen;
import caldoris.hearth.client.screen.SocialScreen;
import caldoris.hearth.social.SocialService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

public final class ChatTabBar {
    private static final int HEIGHT = 12;
    private static final int GAP = 1;
    private static final int PADDING = 4;

    private final List<SocialService.ChatTab> tabs = new ArrayList<>();
    private final List<int[]> bounds = new ArrayList<>();

    public ChatTabBar(int screenWidth, int screenHeight) {
        int y = screenHeight - 27;
        int x = 2;
        for (SocialService.ChatTab tab : currentTabs()) {
            int width = tab.kind() == SocialService.ChatTab.Kind.CONFIGURE
                    ? HEIGHT + 2
                    : Minecraft.getInstance().font.width(tab.label()) + PADDING * 2;
            if (x + width > screenWidth - 2) {
                break;
            }
            tabs.add(tab);
            bounds.add(new int[]{x, y, width, HEIGHT});
            x += width + GAP;
        }
    }

    private static List<SocialService.ChatTab> currentTabs() {
        try {
            return SocialService.get().chatTabs();
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    public int count() {
        return tabs.size();
    }

    public int[] bounds(int index) {
        return bounds.get(index);
    }

    public int indexAt(double mouseX, double mouseY) {
        for (int i = 0; i < bounds.size(); i++) {
            int[] b = bounds.get(i);
            if (mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3]) {
                return i;
            }
        }
        return -1;
    }

    private SocialService.ChatTab live(List<SocialService.ChatTab> fresh, int index) {
        SocialService.ChatTab laidOut = tabs.get(index);
        if (index < fresh.size() && fresh.get(index).label().equals(laidOut.label()) && fresh.get(index).kind() == laidOut.kind()) {
            return fresh.get(index);
        }
        return laidOut;
    }

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<SocialService.ChatTab> fresh = currentTabs();
        GuiCursor.setHand(indexAt(mouseX, mouseY) >= 0);
        for (int i = 0; i < tabs.size(); i++) {
            SocialService.ChatTab tab = live(fresh, i);
            int[] b = bounds.get(i);
            boolean hovered = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];
            g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], hovered ? 0xB0000000 : 0x78000000);
            if (tab.kind() == SocialService.ChatTab.Kind.CONFIGURE) {
                int color = hovered ? 0xFFFFFFFF : 0xFFC7CAD1;
                int ix = b[0] + (b[2] - 8) / 2;
                int iy = b[1] + (b[3] - 7) / 2;
                g.fill(ix, iy, ix + 8, iy + 1, color);
                g.fill(ix, iy + 3, ix + 8, iy + 4, color);
                g.fill(ix, iy + 6, ix + 8, iy + 7, color);
                continue;
            }
            int color = tab.active() ? 0xFF3F9595 : tab.unread() ? 0xFFFFFF55 : 0xFFFFFFFF;
            Minecraft mc = Minecraft.getInstance();
            g.text(mc.font, tab.label(), b[0] + (b[2] - mc.font.width(tab.label()) + 1) / 2, b[1] + (b[3] - 8) / 2, color, true);
        }
    }

    public void activate(int index, Screen current) {
        SocialService.ChatTab tab = tabs.get(index);
        Minecraft minecraft = Minecraft.getInstance();
        if (tab.kind() == SocialService.ChatTab.Kind.CONFIGURE) {
            minecraft.setScreenAndShow(new ChatTabsScreen(current));
        } else if (tab.kind() == SocialService.ChatTab.Kind.HEARTH) {
            minecraft.setScreenAndShow(new SocialScreen(current));
        } else {
            SocialService.get().useChatTab(tab);
        }
    }
}
