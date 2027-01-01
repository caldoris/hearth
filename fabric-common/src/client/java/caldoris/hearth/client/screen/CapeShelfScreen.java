package caldoris.hearth.client.screen;

import caldoris.hearth.cape.CapeRender;
import caldoris.hearth.cape.CapeShelf;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.mixin.client.ScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class CapeShelfScreen extends Screen {
    private static final int CARD_W = 62;
    private static final int CARD_H = 64;

    private static final class Card {
        private final String name;
        private String id;
        private byte[] png;
        private BufferedImage image;
        private boolean loading;
        private boolean missing;

        private Card(String name) {
            this.name = name;
        }
    }

    private final Screen parent;
    private final boolean presets;
    private final BiConsumer<byte[], String> chosen;
    private final List<Card> cards = new ArrayList<>();
    private int scroll;
    private String search = "";
    private boolean scrolling;
    private String note = "";

    public CapeShelfScreen(Screen parent, boolean presets, BiConsumer<byte[], String> chosen) {
        super(Component.literal(presets ? "Vanilla capes" : "Cape library"));
        this.parent = parent;
        this.presets = presets;
        this.chosen = chosen;
        if (presets) {
            for (String name : CapeShelf.VANILLA) {
                cards.add(new Card(name));
            }
        } else {
            loadLibrary();
        }
    }

    public static void above(GuiGraphicsExtractor graphics) {
        try {
            graphics.getClass().getMethod("nextStratum").invoke(graphics);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private void loadLibrary() {
        note = "Loading...";
        background(() -> {
            List<Card> loaded = new ArrayList<>();
            String result;
            try {
                for (CapeShelf.Saved saved : CapeShelf.list()) {
                    Card card = new Card(saved.name);
                    card.id = saved.id;
                    card.png = saved.png;
                    card.image = CapeRender.read(saved.png);
                    loaded.add(card);
                }
                result = loaded.isEmpty() ? "Nothing saved yet. Press Save in the cape editor." : "";
            } catch (IOException | RuntimeException e) {
                result = "Couldn't load your library: " + e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            String said = result;
            Minecraft.getInstance().execute(() -> {
                cards.clear();
                cards.addAll(loaded);
                note = said;
            });
        });
    }

    private static void background(Runnable task) {
        Thread thread = new Thread(task, "hearth-cape-shelf");
        thread.setDaemon(true);
        thread.start();
    }

    private void fetch(Card card) {
        card.loading = true;
        background(() -> {
            byte[] png = null;
            try {
                png = CapeShelf.vanilla(card.name);
            } catch (IOException | RuntimeException e) {
                System.err.println("[Hearth] Couldn't get the " + card.name + " cape: " + e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            byte[] loaded = png;
            Minecraft.getInstance().execute(() -> {
                card.png = loaded;
                card.image = CapeRender.read(loaded);
                card.missing = card.image == null;
                card.loading = false;
            });
        });
    }

    private int columns() {
        return Math.max(1, Math.min(7, (this.width - 40) / CARD_W));
    }

    private int rows() {
        return Math.max(1, Math.min(3, (this.height - 80) / CARD_H));
    }

    private int left() {
        return (this.width - columns() * CARD_W) / 2;
    }

    private int top() {
        return (this.height - rows() * CARD_H) / 2 + 14;
    }

    private List<Card> matching() {
        String wanted = search.toLowerCase(java.util.Locale.ROOT).trim();
        List<Card> found = new ArrayList<>();
        for (Card card : cards) {
            if (card.name.toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
                found.add(card);
            }
        }
        return found;
    }

    private int lines() {
        return (matching().size() + columns() - 1) / columns();
    }

    private int furthest() {
        return Math.max(0, lines() - rows());
    }

    private int barX() {
        return left() + columns() * CARD_W + 2;
    }

    private void scrollTo(double mouseY) {
        double along = (mouseY - top()) / (rows() * CARD_H);
        scroll = Math.max(0, Math.min(furthest(), (int) Math.round(along * lines() - rows() / 2.0)));
    }

    @Override
    protected void init() {
        EditBox box = new EditBox(this.font, this.width / 2 - 80, top() - 22, 160, 16, Component.literal("Search"));
        box.setMaxLength(32);
        box.setHint(Component.literal("Search..."));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            scroll = 0;
        });
        ((ScreenAccessor) (Object) this).invokeAddRenderableOnly(HomeStyle.field(box));
        ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(box);
        this.setFocused(box);
        box.setFocused(true);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.max(0, Math.min(furthest(), scroll + (verticalAmount > 0 ? -1 : 1)));
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (scrolling) {
            scrollTo(event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        scrolling = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.x() >= barX() - 1 && event.x() < barX() + 7 && event.y() >= top() && event.y() < top() + rows() * CARD_H) {
            scrolling = true;
            scrollTo(event.y());
            return true;
        }
        int first = scroll * columns();
        List<Card> shown = matching();
        for (int i = first; i < Math.min(shown.size(), first + columns() * rows()); i++) {
            int x = left() + (i - first) % columns() * CARD_W;
            int y = top() + (i - first) / columns() * CARD_H;
            Card card = shown.get(i);
            if (event.x() < x || event.x() >= x + CARD_W - 2 || event.y() < y || event.y() >= y + CARD_H - 2) {
                continue;
            }
            if (!presets && (event.button() == 1 || event.x() >= x + CARD_W - 14 && event.y() < y + 12)) {
                background(() -> {
                    try {
                        CapeShelf.delete(card.id);
                    } catch (IOException | RuntimeException e) {
                        System.err.println("[Hearth] Couldn't delete a cape: " + e);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    Minecraft.getInstance().execute(this::loadLibrary);
                });
            } else if (card.png != null) {
                onClose();
                chosen.accept(card.png, card.name);
            }
            return true;
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        parent.extractRenderState(graphics, -1000, -1000, partialTick);
        above(graphics);
        graphics.fill(0, 0, this.width, this.height, 0x90000000);
        HomeStyle.glass(graphics, left() - 8, top() - 44, columns() * CARD_W + 20, rows() * CARD_H + 52);
        String title = presets ? "Vanilla capes" : "Cape library";
        graphics.text(this.font, title, (this.width - this.font.width(title)) / 2, top() - 36, HomeStyle.ACCENT, false);
        scroll = Math.min(scroll, furthest());
        int track = rows() * CARD_H - 2;
        int thumb = Math.max(12, track * rows() / Math.max(rows(), lines()));
        int at = furthest() == 0 ? 0 : (track - thumb) * scroll / furthest();
        HomeStyle.round(graphics, barX(), top(), 5, track, 2, 0x60000000);
        HomeStyle.round(graphics, barX(), top() + at, 5, thumb, 2, 0xFFFFFFFF);
        String tipped = null;
        if (!note.isEmpty()) {
            graphics.text(this.font, note, (this.width - this.font.width(note)) / 2, this.height / 2, HomeStyle.MUTED, false);
        }
        int first = scroll * columns();
        List<Card> shown = matching();
        for (int i = first; i < Math.min(shown.size(), first + columns() * rows()); i++) {
            int x = left() + (i - first) % columns() * CARD_W;
            int y = top() + (i - first) / columns() * CARD_H;
            Card card = shown.get(i);
            if (card.png == null && !card.loading && !card.missing) {
                fetch(card);
            }
            boolean hovered = mouseX >= x && mouseX < x + CARD_W - 2 && mouseY >= y && mouseY < y + CARD_H - 2;
            HomeStyle.round(graphics, x, y, CARD_W - 2, CARD_H - 2, 3, hovered ? HomeStyle.HOVER : HomeStyle.ROW);
            if (card.image != null) {
                int unit = Math.max(1, card.image.getWidth() / 64);
                for (int py = 0; py < 16; py++) {
                    for (int px = 0; px < 10; px++) {
                        int argb = card.image.getRGB((1 + px) * unit, (1 + py) * unit);
                        if ((argb >>> 24) != 0) {
                            graphics.fill(x + 15 + px * 3, y + 3 + py * 3, x + 18 + px * 3, y + 6 + py * 3, argb);
                        }
                    }
                }
            } else {
                String wait = card.missing ? "?" : "...";
                graphics.text(this.font, wait, x + (CARD_W - this.font.width(wait)) / 2, y + 22, HomeStyle.MUTED, false);
            }
            String name = this.font.plainSubstrByWidth(card.name, CARD_W - 6);
            graphics.text(this.font, name, x + (CARD_W - 2 - this.font.width(name)) / 2, y + 52, HomeStyle.TEXT, false);
            if (hovered) {
                tipped = card.name;
                if (!presets) {
                    graphics.text(this.font, "x", x + CARD_W - 11, y + 2, 0xFFFF5555, false);
                }
            }
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (tipped != null) {
            above(graphics);
            HomeStyle.tip(graphics, this.font, tipped, null, mouseX, mouseY, this.width, this.height);
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }
}
