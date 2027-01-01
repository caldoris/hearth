package caldoris.hearth.client.screen;

import caldoris.hearth.cape.CapeRender;
import caldoris.hearth.cape.Capes;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.mixin.client.ScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.UUID;

public final class CapeProvidersScreen extends Screen {
    private static final int PANEL_W = 300;
    private static final int PANEL_H = 176;
    private static final int ROW_H = 18;

    private final Screen parent;
    private final Runnable changed;
    private final String[] names = new String[Capes.PROVIDERS.length + 1];
    private final String[] results = new String[Capes.PROVIDERS.length + 1];
    private final BufferedImage[] found = new BufferedImage[Capes.PROVIDERS.length + 1];
    private String player = PlayerIdentity.localUsername();
    private int search;

    public CapeProvidersScreen(Screen parent, Runnable changed) {
        super(Component.literal("Cape providers"));
        this.parent = parent;
        this.changed = changed;
        names[0] = Capes.HEARTH;
        System.arraycopy(Capes.PROVIDERS, 0, names, 1, Capes.PROVIDERS.length);
    }

    private int left() {
        return (this.width - PANEL_W) / 2;
    }

    private int top() {
        return Math.max(4, (this.height - PANEL_H) / 2);
    }

    @Override
    protected void init() {
        int y = top() + 26 + names.length * ROW_H + 4;
        EditBox box = new EditBox(this.font, left() + 10, y, 180, 16, Component.literal("Player name"));
        box.setMaxLength(16);
        box.setValue(player);
        box.setResponder(text -> player = text.trim());
        ((ScreenAccessor) (Object) this).invokeAddRenderableOnly(HomeStyle.field(box));
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(box);
        Button check = Button.builder(Component.literal("Test player"), b -> test()).bounds(left() + 196, y, 94, 16).build();
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(check);
        Button done = Button.builder(Component.literal("Done"), b -> onClose()).bounds(left() + 50, y + 22, 200, 18).build();
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(done);
    }

    private void test() {
        String name = player;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            results[0] = "Type a username";
            return;
        }
        int current = ++search;
        for (int i = 0; i < names.length; i++) {
            results[i] = "Checking...";
            found[i] = null;
        }
        Thread thread = new Thread(() -> {
            UUID id = null;
            String problem = "No such player";
            try {
                id = Capes.idOf(name);
            } catch (IOException | RuntimeException e) {
                problem = "Can't look up names";
            }
            for (int i = 0; i < names.length; i++) {
                int row = i;
                String result = problem;
                BufferedImage cape = null;
                if (id != null) {
                    try {
                        cape = CapeRender.read(Capes.load(names[i], id, name));
                        result = cape == null ? "No cape" : "Has a cape";
                    } catch (IOException | RuntimeException e) {
                        result = "Couldn't reach it";
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                String said = result;
                BufferedImage shown = cape;
                Minecraft.getInstance().execute(() -> {
                    if (current == search) {
                        results[row] = said;
                        found[row] = shown;
                    }
                });
            }
        }, "hearth-cape-test");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        for (int i = 0; i < names.length; i++) {
            int y = top() + 26 + i * ROW_H;
            if (event.x() >= left() + 8 && event.x() < left() + PANEL_W - 8 && event.y() >= y && event.y() < y + ROW_H - 2) {
                Capes.setEnabled(names[i], !Capes.enabled(names[i]));
                changed.run();
                return true;
            }
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (parent != null) {
            parent.extractRenderState(graphics, -1000, -1000, partialTick);
            CapeShelfScreen.above(graphics);
        }
        graphics.fill(0, 0, this.width, this.height, 0x90000000);
        int x = left();
        int y = top();
        HomeStyle.glass(graphics, x, y, PANEL_W, PANEL_H);
        String title = "Cape providers";
        graphics.text(this.font, title, x + (PANEL_W - this.font.width(title)) / 2, y + 7, HomeStyle.ACCENT, false);
        graphics.fill(x + 8, y + 20, x + PANEL_W - 8, y + 21, HomeStyle.DIVIDER);
        for (int i = 0; i < names.length; i++) {
            int row = y + 26 + i * ROW_H;
            boolean hovered = mouseX >= x + 8 && mouseX < x + PANEL_W - 8 && mouseY >= row && mouseY < row + ROW_H - 2;
            HomeStyle.round(graphics, x + 8, row, PANEL_W - 16, ROW_H - 2, 3, hovered ? HomeStyle.HOVER : HomeStyle.ROW);
            graphics.text(this.font, names[i], x + 14, row + 4, HomeStyle.TEXT, false);
            if (results[i] != null) {
                graphics.text(this.font, results[i], x + 122, row + 4, HomeStyle.MUTED, false);
            }
            BufferedImage cape = found[i];
            if (cape != null) {
                for (int py = 0; py < 16; py++) {
                    for (int px = 0; px < 10; px++) {
                        int argb = cape.getRGB((1 + px) * cape.getWidth() / 64, (1 + py) * cape.getHeight() / 32);
                        if ((argb >>> 24) != 0) {
                            graphics.fill(x + 232 + px, row + py, x + 233 + px, row + py + 1, argb);
                        }
                    }
                }
            }
            boolean on = Capes.enabled(names[i]);
            int knob = x + PANEL_W - 38;
            HomeStyle.round(graphics, knob, row + 3, 24, 10, 5, on ? HomeStyle.FILL : HomeStyle.TRACK_OFF);
            HomeStyle.round(graphics, on ? knob + 15 : knob + 1, row + 4, 8, 8, 4, HomeStyle.KNOB);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }
}
