package caldoris.hearth.client.screen;

import caldoris.hearth.client.CursorHover;
import caldoris.hearth.client.GuiImages;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.client.ImageTools;
import caldoris.hearth.mixin.client.ScreenAccessor;
import caldoris.hearth.skin.editor.ShotEditorSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class ScreenshotsScreen extends Screen {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;
    private static final int BUTTON_HEIGHT = 18;
    private static final int GAP = 6;
    private static final int HEADER = 14;
    private static final int GRID_TOP = 32;
    private static final int MENU_W = 96;
    private static final int MENU_ROW = 18;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US);
    private static final String[] GROUPINGS = {"Month", "Week", "Day"};
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MMM d, yyyy  h:mm a", Locale.getDefault());
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "hearth-screenshot-thumbs");
        thread.setDaemon(true);
        return thread;
    });

    private final Screen parent;
    private final Consumer<Path> onPick;

    private List<Path> files = new ArrayList<>();
    private boolean listLoaded;
    private Path reselect;
    private int selected = 0;

    private int columns = 1;
    private int thumbWidth = 96;
    private int thumbHeight = 54;
    private int gridLeft;
    private int[] itemX = new int[0];
    private int[] itemY = new int[0];
    private final List<String> headers = new ArrayList<>();
    private final List<Integer> headerY = new ArrayList<>();
    private int contentHeight;
    private float scroll;
    private float scrollTarget;
    private long lastFrameNanos;
    private boolean draggingBar;

    private final Map<String, GuiImages.Tex> thumbs = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final Set<String> failed = new HashSet<>();
    private final Set<Path> wanted = ConcurrentHashMap.newKeySet();
    private int thumbW;
    private int thumbH;

    private boolean confirmDelete;
    private boolean keyboard;
    private int menuIndex = -1;
    private int menuX;
    private int menuY;
    private int hoverIndex = -1;
    private long hoverSince;
    private long statusUntil;
    private String status = "";
    private int statusColor = GRAY;

    public ScreenshotsScreen(Screen parent, Consumer<Path> onPick) {
        super(Component.literal("Screenshots"));
        this.parent = parent;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        layout();
        rebuild();
        loadList();
    }

    private void loadList() {
        Thread thread = new Thread(() -> {
            List<Path> found = new ArrayList<>();
            Path dir = ImageTools.screenshotsDir();
            if (Files.isDirectory(dir)) {
                try (Stream<Path> stream = Files.list(dir)) {
                    stream.filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return Files.isRegularFile(path) && (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"));
                    }).forEach(found::add);
                } catch (IOException ignored) {
                }
            }
            found.sort((a, b) -> Long.compare(modified(b), modified(a)));
            Minecraft.getInstance().execute(() -> {
                Path keep = reselect != null ? reselect : (listLoaded && !files.isEmpty() && selected < files.size() ? files.get(selected) : null);
                reselect = null;
                files = found;
                listLoaded = true;
                int index = keep == null ? -1 : files.indexOf(keep);
                selected = index >= 0 ? index : Math.max(0, Math.min(selected, files.size() - 1));
                layout();
                if (keep != null) {
                    reveal(selected);
                }
                rebuild();
            });
        }, "hearth-screenshot-list");
        thread.setDaemon(true);
        thread.start();
    }

    private static long modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private <T extends GuiEventListener & Renderable> T addOurWidget(T widget) {
        return ((ScreenAccessor) (Object) this).invokeAddRenderableWidget(widget);
    }

    private Button addButton(int x, int y, int w, String label, Button.OnPress onPress) {
        return addOurWidget(Button.builder(Component.literal(label), onPress).bounds(x, y, w, BUTTON_HEIGHT).build());
    }

    private void rebuild() {
        ((ScreenAccessor) (Object) this).invokeClearWidgets();
        this.setFocused(null);
        addButton(6, 6, 44, "Back", b -> onClose());
        if (!files.isEmpty()) {
            addButton(this.width - 82, 6, 76, "By " + grouping(), b -> nextGrouping());
        }
    }

    private String[] menuLabels() {
        return onPick != null ? new String[]{"Attach", "Show File"}
                : new String[]{"Open", "Send", "Copy", "Show File", confirmDelete ? "Sure?" : "Delete"};
    }

    private int menuRowAt(double mouseX, double mouseY) {
        if (menuIndex < 0 || mouseX < menuX || mouseX >= menuX + MENU_W || mouseY < menuY + 3) {
            return -1;
        }
        int row = (int) ((mouseY - menuY - 3) / MENU_ROW);
        return row < menuLabels().length ? row : -1;
    }

    private void openContextMenu(int index, double mouseX, double mouseY) {
        selected = index;
        confirmDelete = false;
        menuIndex = index;
        menuX = (int) Math.min(mouseX, this.width - MENU_W - 4);
        menuY = (int) Math.min(mouseY, this.height - (menuLabels().length * MENU_ROW + 6) - 4);
    }

    private void press(String label) {
        if (label.equals("Delete") || label.equals("Sure?")) {
            deleteSelected();
            return;
        }
        menuIndex = -1;
        switch (label) {
            case "Attach" -> attach();
            case "Open" -> openSelected();
            case "Send" -> sendSelected();
            case "Copy" -> copySelected();
            case "Show File" -> showFile();
            default -> {
            }
        }
    }

    private void sendSelected() {
        Path file = current();
        if (file != null) {
            Minecraft.getInstance().setScreenAndShow(new ScreenshotEditorScreen(this, file, saved -> reselect = saved).andSend());
        }
    }

    private static String grouping() {
        String saved = ShotEditorSettings.get().viewerGroups;
        return "Week".equals(saved) || "Day".equals(saved) ? saved : "Month";
    }

    private void nextGrouping() {
        int at = java.util.Arrays.asList(GROUPINGS).indexOf(grouping());
        ShotEditorSettings.get().viewerGroups = GROUPINGS[(at + 1) % GROUPINGS.length];
        ShotEditorSettings.get().save();
        layout();
        scrollTarget = 0;
        reveal(selected);
        scroll = scrollTarget;
        rebuild();
    }

    private static String headingFor(LocalDate date, LocalDate today) {
        switch (grouping()) {
            case "Day":
                return date.equals(today) ? "Today" : date.equals(today.minusDays(1)) ? "Yesterday" : DAY.format(date);
            case "Week":
                LocalDate start = date.minusDays(date.getDayOfWeek().getValue() % 7);
                LocalDate thisWeek = today.minusDays(today.getDayOfWeek().getValue() % 7);
                return start.equals(thisWeek) ? "This week" : start.equals(thisWeek.minusWeeks(1)) ? "Last week"
                        : "Week of " + DAY.format(start);
            default:
                return date.getYear() == today.getYear() && date.getMonthValue() == today.getMonthValue() ? "This month" : MONTH.format(date);
        }
    }

    private int viewHeight() {
        return Math.max(40, this.height - GRID_TOP - 6);
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - viewHeight());
    }

    private void layout() {
        int room = Math.max(100, Math.min(this.width - 40, 620));
        columns = Math.max(2, Math.min(6, (room + GAP) / (104 + GAP)));
        thumbWidth = (room - (columns - 1) * GAP) / columns;
        thumbHeight = thumbWidth * 9 / 16;
        gridLeft = (this.width - (columns * thumbWidth + (columns - 1) * GAP)) / 2;
        itemX = new int[files.size()];
        itemY = new int[files.size()];
        headers.clear();
        headerY.clear();
        LocalDate today = LocalDate.now();
        String heading = null;
        int column = 0;
        int y = 0;
        for (int i = 0; i < files.size(); i++) {
            LocalDate date = Instant.ofEpochMilli(modified(files.get(i))).atZone(ZoneId.systemDefault()).toLocalDate();
            String under = headingFor(date, today);
            if (!under.equals(heading)) {
                if (column > 0) {
                    y += thumbHeight + GAP;
                    column = 0;
                }
                heading = under;
                headers.add(under);
                headerY.add(y);
                y += HEADER;
            }
            itemX[i] = gridLeft + column * (thumbWidth + GAP);
            itemY[i] = y;
            if (++column == columns) {
                column = 0;
                y += thumbHeight + GAP;
            }
        }
        contentHeight = y + (column > 0 ? thumbHeight : 0) + 2;
        scrollTarget = clampScroll(scrollTarget);
        scroll = clampScroll(scroll);
    }

    private float clampScroll(float value) {
        return Math.max(0, Math.min(maxScroll(), value));
    }

    private void reveal(int index) {
        if (index < 0 || index >= itemY.length) {
            return;
        }
        float top = itemY[index] - HEADER;
        float bottom = itemY[index] + thumbHeight + 2;
        if (top < scrollTarget) {
            scrollTarget = clampScroll(top);
        } else if (bottom > scrollTarget + viewHeight()) {
            scrollTarget = clampScroll(bottom - viewHeight());
        }
    }

    private int barX() {
        return Math.min(this.width - 8, gridLeft + columns * (thumbWidth + GAP) + 2);
    }

    private int barHeight() {
        return Math.max(16, viewHeight() * viewHeight() / Math.max(viewHeight(), contentHeight));
    }

    private void dragBar(double mouseY) {
        double travel = Math.max(1, viewHeight() - barHeight());
        scrollTarget = clampScroll((float) ((mouseY - GRID_TOP - barHeight() / 2.0) / travel * maxScroll()));
        scroll = scrollTarget;
    }

    private int indexAt(double mouseX, double mouseY) {
        if (mouseY < GRID_TOP || mouseY >= GRID_TOP + viewHeight()) {
            return -1;
        }
        for (int i = 0; i < itemY.length; i++) {
            float y = GRID_TOP + itemY[i] - scroll;
            if (mouseX >= itemX[i] && mouseX < itemX[i] + thumbWidth && mouseY >= y && mouseY < y + thumbHeight) {
                return i;
            }
        }
        return -1;
    }

    private void select(int index) {
        selected = Math.max(0, Math.min(files.size() - 1, index));
        confirmDelete = false;
        status = "";
    }

    private Path current() {
        return files.isEmpty() ? null : files.get(Math.max(0, Math.min(selected, files.size() - 1)));
    }

    private void say(String message, int color) {
        status = message;
        statusColor = color;
        statusUntil = System.currentTimeMillis() + 3000;
    }

    private void attach() {
        Path file = current();
        if (file != null && onPick != null) {
            onPick.accept(file);
            Minecraft.getInstance().setScreenAndShow(parent);
        }
    }

    private void openSelected() {
        Path file = current();
        if (file != null) {
            Minecraft.getInstance().setScreenAndShow(new ScreenshotEditorScreen(this, file, saved -> reselect = saved));
        }
    }

    private void copySelected() {
        Path file = current();
        if (file != null) {
            say("Copying...", YELLOW);
            ImageTools.copyImage(file, message -> say(message, GREEN));
        }
    }

    private void showFile() {
        Path file = current();
        if (file == null) {
            return;
        }
        try {
            ImageTools.showInFolder(file);
            say("Opened its folder.", GREEN);
        } catch (IOException | RuntimeException e) {
            say("Couldn't open the folder: " + e.getMessage(), RED);
        }
    }

    private void deleteSelected() {
        Path file = current();
        if (file == null) {
            return;
        }
        if (!confirmDelete) {
            confirmDelete = true;
            return;
        }
        confirmDelete = false;
        menuIndex = -1;
        try {
            Files.deleteIfExists(file);
            files.remove(file);
            forget(file);
            selected = Math.max(0, Math.min(selected, files.size() - 1));
            layout();
            say("Deleted.", GREEN);
        } catch (IOException e) {
            say("Couldn't delete it: " + e.getMessage(), RED);
        }
        rebuild();
    }

    private GuiImages.Tex thumbFor(Path file) {
        int w = GuiImages.pixels(thumbWidth);
        int h = GuiImages.pixels(thumbHeight);
        if (w != thumbW || h != thumbH) {
            for (GuiImages.Tex tex : thumbs.values()) {
                GuiImages.release(tex);
            }
            thumbs.clear();
            failed.clear();
            thumbW = w;
            thumbH = h;
        }
        String key = file + "|" + w + "x" + h;
        GuiImages.Tex ready = thumbs.get(key);
        if (ready != null || failed.contains(key) || !loading.add(key)) {
            return ready;
        }
        LOADER.execute(() -> {
            if (!wanted.contains(file)) {
                Minecraft.getInstance().execute(() -> loading.remove(key));
                return;
            }
            byte[] png = null;
            try {
                BufferedImage image = ImageIO.read(file.toFile());
                if (image != null) {
                    int cropW = Math.max(1, (int) Math.min(image.getWidth(), image.getHeight() * (long) w / Math.max(1, h)));
                    int cropH = Math.max(1, (int) Math.min(image.getHeight(), image.getWidth() * (long) h / Math.max(1, w)));
                    png = GuiImages.scaledPng(image.getSubimage((image.getWidth() - cropW) / 2, (image.getHeight() - cropH) / 2, cropW, cropH), w, h);
                }
            } catch (IOException | RuntimeException e) {
            }
            byte[] finalPng = png;
            Minecraft.getInstance().execute(() -> {
                GuiImages.Tex tex = finalPng == null ? null : GuiImages.register(finalPng, w, h);
                loading.remove(key);
                if (tex == null) {
                    failed.add(key);
                } else if (w == thumbW && h == thumbH) {
                    thumbs.put(key, tex);
                } else {
                    GuiImages.release(tex);
                }
            });
        });
        return null;
    }

    private void forget(Path file) {
        for (String key : new ArrayList<>(thumbs.keySet())) {
            if (key.startsWith(file + "|")) {
                GuiImages.release(thumbs.remove(key));
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        long now = System.nanoTime();
        float seconds = lastFrameNanos == 0 ? 0.0F : Math.min(0.1F, (now - lastFrameNanos) / 1.0e9F);
        lastFrameNanos = now;
        scroll += (scrollTarget - scroll) * (1.0F - (float) Math.exp(-18.0 * seconds));
        if (Math.abs(scrollTarget - scroll) < 0.5F) {
            scroll = scrollTarget;
        }

        boolean over = false;
        if (!listLoaded) {
            center(graphics, "Looking for your screenshots...", this.height / 2, GRAY);
        } else if (files.isEmpty()) {
            center(graphics, "No screenshots yet - press F2 in game to take one.", this.height / 2, GRAY);
        } else {
            over = drawGrid(graphics, mouseX, mouseY);
            drawOverlays(graphics, mouseX, mouseY);
        }
        CursorHover.update(this, mouseX, mouseY, over || menuRowAt(mouseX, mouseY) >= 0, false);
    }

    private void drawOverlays(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!status.isEmpty() && System.currentTimeMillis() < statusUntil) {
            int w = this.font.width(status) + 16;
            HomeStyle.glass(graphics, (this.width - w) / 2, this.height - 28, w, 20);
            graphics.text(this.font, status, (this.width - w) / 2 + 8, this.height - 22, statusColor, false);
        }
        int over = menuIndex >= 0 || draggingBar ? -1 : indexAt(mouseX, mouseY);
        if (over != hoverIndex) {
            hoverIndex = over;
            hoverSince = System.currentTimeMillis();
        }
        if (over >= 0 && over < files.size() && System.currentTimeMillis() - hoverSince > 500) {
            Path file = files.get(over);
            HomeStyle.tip(graphics, this.font, file.getFileName().toString(),
                    STAMP.format(Instant.ofEpochMilli(modified(file)).atZone(ZoneId.systemDefault()))
                            + ". Right-click for more.", mouseX, mouseY, this.width, this.height);
        }
        if (menuIndex >= 0) {
            String[] labels = menuLabels();
            HomeStyle.glass(graphics, menuX, menuY, MENU_W, labels.length * MENU_ROW + 6);
            for (int i = 0; i < labels.length; i++) {
                int y = menuY + 3 + i * MENU_ROW;
                if (menuRowAt(mouseX, mouseY) == i) {
                    HomeStyle.round(graphics, menuX + 3, y, MENU_W - 6, MENU_ROW, 3, HomeStyle.HOVER);
                }
                boolean danger = labels[i].equals("Delete") || labels[i].equals("Sure?");
                graphics.text(this.font, labels[i], menuX + 9, y + 5, danger ? 0xFFFF7B7B : HomeStyle.TEXT, false);
            }
        }
    }

    private boolean drawGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int bottom = GRID_TOP + viewHeight();
        int hovered = draggingBar ? -1 : indexAt(mouseX, mouseY);
        wanted.clear();
        graphics.enableScissor(0, GRID_TOP, this.width, bottom);
        for (int i = 0; i < headers.size(); i++) {
            int y = Math.round(GRID_TOP + headerY.get(i) - scroll);
            if (y > GRID_TOP - HEADER && y < bottom) {
                graphics.text(this.font, headers.get(i), gridLeft, y + 2, WHITE, true);
            }
        }
        for (int i = 0; i < files.size(); i++) {
            int x = itemX[i];
            int y = Math.round(GRID_TOP + itemY[i] - scroll);
            if (y + thumbHeight < GRID_TOP - viewHeight() * 2 || y > bottom + viewHeight() * 2) {
                forget(files.get(i));
                continue;
            }
            if (y + thumbHeight <= GRID_TOP || y >= bottom) {
                continue;
            }
            wanted.add(files.get(i));
            GuiImages.Tex tex = thumbFor(files.get(i));
            if (!GuiImages.draw(graphics, tex, x, y, thumbWidth, thumbHeight)) {
                graphics.fill(x, y, x + thumbWidth, y + thumbHeight, 0x66000000);
            }
            if (i == menuIndex || i == hovered || (keyboard && i == selected)) {
                int color = HomeStyle.ACCENT;
                graphics.fill(x - 1, y - 1, x + thumbWidth + 1, y, color);
                graphics.fill(x - 1, y + thumbHeight, x + thumbWidth + 1, y + thumbHeight + 1, color);
                graphics.fill(x - 1, y, x, y + thumbHeight, color);
                graphics.fill(x + thumbWidth, y, x + thumbWidth + 1, y + thumbHeight, color);
            }
        }
        graphics.disableScissor();

        boolean overBar = false;
        if (maxScroll() > 0) {
            int x = barX();
            int h = barHeight();
            int y = GRID_TOP + Math.round((viewHeight() - h) * (scroll / maxScroll()));
            overBar = draggingBar || (mouseX >= x - 3 && mouseX < x + 8 && mouseY >= GRID_TOP && mouseY < bottom);
            graphics.fill(x + 1, GRID_TOP, x + 3, bottom, 0x33FFFFFF);
            HomeStyle.round(graphics, x, y, 4, h, 2, overBar ? HomeStyle.ACCENT : 0xAAFFFFFF);
            if (draggingBar && !headers.isEmpty()) {
                int at = 0;
                for (int i = 0; i < headerY.size(); i++) {
                    if (headerY.get(i) <= scroll + viewHeight() / 3.0F) {
                        at = i;
                    }
                }
                String day = headers.get(at);
                int w = this.font.width(day) + 12;
                HomeStyle.round(graphics, x - w - 4, y + h / 2 - 8, w, 16, 3, HomeStyle.PANEL);
                graphics.text(this.font, day, x - w + 2, y + h / 2 - 4, WHITE, false);
            }
        }
        return hovered >= 0 || overBar;
    }

    private void center(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.text(this.font, text, (this.width - this.font.width(text)) / 2, y, color, true);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (menuIndex >= 0) {
            int row = menuRowAt(event.x(), event.y());
            if (row >= 0 && event.button() == 0) {
                press(menuLabels()[row]);
            } else {
                menuIndex = -1;
                confirmDelete = false;
            }
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (!listLoaded || files.isEmpty()) {
            return false;
        }
        if (event.button() == 0 && maxScroll() > 0 && event.x() >= barX() - 3 && event.x() < barX() + 8 && event.y() >= GRID_TOP
                && event.y() < GRID_TOP + viewHeight()) {
            draggingBar = true;
            dragBar(event.y());
            return true;
        }
        int index = indexAt(event.x(), event.y());
        if (index < 0) {
            return false;
        }
        if (event.button() == 1) {
            openContextMenu(index, event.x(), event.y());
        } else if (event.button() == 0) {
            selected = index;
            if (onPick != null) {
                attach();
            } else {
                openSelected();
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingBar) {
            dragBar(event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingBar) {
            draggingBar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        menuIndex = -1;
        if (listLoaded && !files.isEmpty() && verticalAmount != 0) {
            scrollTarget = clampScroll(scrollTarget - (float) Math.signum(verticalAmount) * (thumbHeight + GAP) * 1.5F);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (listLoaded && !files.isEmpty()) {
            int step = key == 263 ? -1 : key == 262 ? 1 : key == 265 ? -columns : key == 264 ? columns : 0;
            if (step != 0) {
                keyboard = true;
                select(selected + step);
                reveal(selected);
                return true;
            }
            if (key == 266 || key == 267) {
                scrollTarget = clampScroll(scrollTarget + (key == 266 ? -viewHeight() : viewHeight()));
                return true;
            }
            if (key == 268 || key == 269) {
                scrollTarget = key == 268 ? 0 : maxScroll();
                return true;
            }
            if (key == 257) {
                if (onPick != null) {
                    attach();
                } else {
                    openSelected();
                }
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        for (GuiImages.Tex tex : thumbs.values()) {
            GuiImages.release(tex);
        }
        thumbs.clear();
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
