package caldoris.hearth.client.screen;

import caldoris.hearth.mixin.client.ScreenAccessor;
import net.minecraft.client.gui.components.EditBox;
import caldoris.hearth.client.CursorHover;
import caldoris.hearth.social.SocialService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

public class ChatTabsScreen extends Screen {
    private static final int ROW = 16;
    private static final int MAX_ROWS = 9;
    private static final int PANEL_WIDTH = 230;
    private static final int EDGE = 0x443F9595;
    private static final int GREEN = 0xFF1F5C5C;
    private static final int OFF = 0xFF3A4046;

    private final Screen parent;
    private List<SocialService.TabChoice> choices;
    private int scroll;
    private String search = "";
    private EditBox searchBox;

    public ChatTabsScreen(Screen parent) {
        super(Component.literal("Chat buttons"));
        this.parent = parent;
        this.choices = found();
    }

    private List<SocialService.TabChoice> found() {
        String wanted = search.toLowerCase(java.util.Locale.ROOT);
        List<SocialService.TabChoice> list = new java.util.ArrayList<>(SocialService.get().configurableTabs());
        list.removeIf(choice -> !choice.label().toLowerCase(java.util.Locale.ROOT).contains(wanted));
        list.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        return list;
    }

    @Override
    protected void init() {
        ((ScreenAccessor) (Object) this).invokeClearWidgets();
        searchBox = new EditBox(this.font, panelX() + 8, panelY() + 40, PANEL_WIDTH - 16, 18,
                Component.literal("Search"));
        searchBox.setHint(Component.literal("Search..."));
        searchBox.setValue(search);
        searchBox.setResponder(text -> {
            search = text;
            scroll = 0;
            choices = found();
        });
        searchBox.setBordered(true);
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(searchBox);
        this.setFocused(searchBox);
        searchBox.setFocused(true);
    }

    private int rows() {
        return Math.max(1, Math.min(MAX_ROWS, SocialService.get().configurableTabs().size()));
    }

    private int panelHeight() {
        return 76 + rows() * ROW + 12;
    }

    private int panelX() {
        return (this.width - PANEL_WIDTH) / 2;
    }

    private int panelY() {
        return (this.height - panelHeight()) / 2;
    }

    private int listY() {
        return panelY() + 66;
    }

    private static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int r = Math.min(3, Math.min(w, h) / 2);
        g.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = r - i;
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        drawScreen(graphics, mouseX, mouseY, partialTick);
        updateCursor(mouseX, mouseY);
    }

    private void updateCursor(int mouseX, int mouseY) {
        int x = panelX();
        int listY = listY();
        boolean overRow = mouseX >= x + 6 && mouseX < x + PANEL_WIDTH - 6 && mouseY >= listY && mouseY < listY + MAX_ROWS * ROW
                && scroll + (int) ((mouseY - listY) / ROW) < choices.size();
        CursorHover.update(this, mouseX, mouseY, overRow, false);
    }

    private void drawScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int x = panelX();
        int y = panelY();
        int h = panelHeight();
        caldoris.hearth.client.HomeStyle.glass(graphics, x, y, PANEL_WIDTH, h);
        String title = "Chat buttons";
        graphics.text(this.font, title, x + (PANEL_WIDTH - this.font.width(title)) / 2, y + 9, 0xFF3F9595, false);
        String note = this.font.plainSubstrByWidth("Hearth, Server chat and Guild chat are always there.", PANEL_WIDTH - 16);
        graphics.text(this.font, note, x + (PANEL_WIDTH - this.font.width(note)) / 2, y + 22, 0xFF949BA4, false);
        graphics.fill(x + 8, y + 34, x + PANEL_WIDTH - 8, y + 35, EDGE);
        int listY = listY();
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (choices.isEmpty()) {
            String none = search.isEmpty() ? "Add a friend or join a group chat to make buttons for them." : "No matches.";
            int ty = listY + 2;
            for (String line : wrap(none, PANEL_WIDTH - 24)) {
                graphics.text(this.font, line, x + 12, ty, 0xFFC7CAD1, false);
                ty += 10;
            }
        }
        for (int i = 0; i < MAX_ROWS && scroll + i < choices.size(); i++) {
            SocialService.TabChoice choice = choices.get(scroll + i);
            int ry = listY + i * ROW;
            boolean hover = mouseX >= x + 6 && mouseX < x + PANEL_WIDTH - 6 && mouseY >= ry && mouseY < ry + ROW;
            if (hover) {
                rounded(graphics, x + 6, ry, PANEL_WIDTH - 12, ROW, 0x40FFFFFF);
            }
            String label = this.font.plainSubstrByWidth(choice.label(), PANEL_WIDTH - 66);
            graphics.text(this.font, label, x + 14, ry + (ROW - 8) / 2, hover || choice.enabled() ? 0xFFFFFFFF : 0xFFC7CAD1, false);
            int sw = 22;
            int sh = 12;
            int sx = x + PANEL_WIDTH - 16 - sw;
            int sy = ry + (ROW - sh) / 2;
            rounded(graphics, sx, sy, sw, sh, choice.enabled() ? GREEN : OFF);
            int knob = sh - 4;
            rounded(graphics, choice.enabled() ? sx + sw - knob - 2 : sx + 2, sy + 2, knob, knob, 0xFFFFFFFF);
        }
        if (choices.size() > MAX_ROWS) {
            int trackH = MAX_ROWS * ROW;
            int thumb = Math.max(8, trackH * MAX_ROWS / choices.size());
            int thumbTop = listY + (trackH - thumb) * scroll / Math.max(1, choices.size() - MAX_ROWS);
            graphics.fill(x + PANEL_WIDTH - 8, listY, x + PANEL_WIDTH - 6, listY + trackH, 0x33FFFFFF);
            graphics.fill(x + PANEL_WIDTH - 8, thumbTop, x + PANEL_WIDTH - 6, thumbTop + thumb, 0xCCFFFFFF);
        }
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String attempt = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && this.font.width(attempt) > maxWidth) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(attempt);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int x = panelX();
        int listY = listY();
        if (event.button() == 0 && event.x() >= x + 6 && event.x() < x + PANEL_WIDTH - 6
                && event.y() >= listY && event.y() < listY + MAX_ROWS * ROW) {
            int index = scroll + (int) ((event.y() - listY) / ROW);
            if (index >= 0 && index < choices.size()) {
                SocialService.TabChoice choice = choices.get(index);
                SocialService.get().setChatTabEnabled(choice.key(), !choice.enabled());
                choices = found();
                return true;
            }
        }
        if (event.x() < x || event.x() >= x + PANEL_WIDTH || event.y() < panelY() || event.y() >= panelY() + panelHeight()) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (choices.size() > MAX_ROWS && verticalAmount != 0) {
            scroll = Math.max(0, Math.min(choices.size() - MAX_ROWS, scroll + (verticalAmount > 0 ? -1 : 1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
