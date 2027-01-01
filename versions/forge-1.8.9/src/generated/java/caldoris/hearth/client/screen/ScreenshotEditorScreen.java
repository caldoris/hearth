package caldoris.hearth.client.screen;


import caldoris.hearth.util.Compat;
import caldoris.hearth.client.CursorHover;
import caldoris.hearth.client.ChatImages;
import caldoris.hearth.client.GuiCursor;
import caldoris.hearth.client.GuiImages;
import caldoris.hearth.client.SendTargets;
import caldoris.hearth.client.ImageTools;
import caldoris.hearth.client.PixelIcons;
import caldoris.hearth.skin.editor.EditorSettings;
import caldoris.hearth.skin.editor.ShotEditorSettings;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.EditBox;
import caldoris.hearth.compat.Renderable;
import caldoris.hearth.compat.GuiEventListener;
import caldoris.hearth.compat.Screen;
import caldoris.hearth.compat.CharacterEvent;
import caldoris.hearth.compat.KeyEvent;
import caldoris.hearth.compat.MouseButtonEvent;
import caldoris.hearth.compat.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;

public class ScreenshotEditorScreen extends Screen {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;

    private static final int LEFT_W = 62;
    private static final int RIGHT_W = 70;
    private static final int ROW = 16;
    private static final int PITCH = 17;
    private static final int RING_OUT = 35;
    private static final int RING_IN = 28;
    private static final int SQUARE = 36;
    private static final int FILL_TOLERANCE = 40;

    private enum Tool {PEN, ERASER, FILL, PICK, SELECT, LINE, BOX, CIRCLE, TEXT, CROP}

    private enum Modal {NONE, FILE, CONTROLS, SETTINGS, SAVE_AS, RENAME, LEAVE, SEND}

    private static final int SEND_ROWS = 6;
    private String sendSearch = "";
    private int sendScroll;
    private boolean openSend;

    private enum Drag {NONE, HUE, SV}

    private static final class Mark {
        private final int kind;
        private final int color;
        private final float thickness;
        private final List<float[]> points;
        private final String text;
        private final float textSize;

        public Mark(int kind, int color, float thickness, List<float[]> points, String text, float textSize) {
            this.kind = kind;
            this.color = color;
            this.thickness = thickness;
            this.points = points;
            this.text = text;
            this.textSize = textSize;
        }

        public int kind() { return kind; }

        public int color() { return color; }

        public float thickness() { return thickness; }

        public List<float[]> points() { return points; }

        public String text() { return text; }

        public float textSize() { return textSize; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Mark)) return false;
            Mark that = (Mark) o;
            return kind == that.kind && color == that.color && Float.compare(thickness, that.thickness) == 0 && java.util.Objects.equals(points, that.points) && java.util.Objects.equals(text, that.text) && Float.compare(textSize, that.textSize) == 0;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { kind, color, thickness, points, text, textSize });
        }

        @Override
        public String toString() {
            return "Mark[" + "kind=" + kind + ", " + "color=" + color + ", " + "thickness=" + thickness + ", " + "points=" + points + ", " + "text=" + text + ", " + "textSize=" + textSize + "]";
        }
    }

    private interface Step {
        Step apply();
    }

    private final Screen parent;
    private Path file;
    private final String chatImageId;
    private final Consumer<Path> onSaved;
    private final ShotEditorSettings keys = ShotEditorSettings.get();
    private boolean settingsDirty;

    private BufferedImage image;
    private String loadError;
    private boolean loading = true;

    private List<Mark> marks = new ArrayList<>();
    private final List<Step> undoStack = new ArrayList<>();
    private final List<Step> redoStack = new ArrayList<>();
    private Tool tool = Tool.PEN;
    private Tool toolBeforePick = Tool.PEN;
    private int brushSize = 4;

    private float hue;
    private float sat;
    private float val;
    private EditBox hexBox;
    private boolean updatingHex;
    private int pickerCx;
    private int pickerCy;
    private Drag drag = Drag.NONE;

    private int viewX;
    private int viewY;
    private int viewW;
    private int viewH;
    private float[] cropDraftA;
    private float[] cropDraftB;

    private boolean drawing;
    private boolean erasePushed;
    private final List<float[]> draft = new ArrayList<>();

    private final List<Mark> selected = new ArrayList<>();
    private boolean moving;
    private boolean moveStarted;
    private Mark clickedText;
    private float moveLastX;
    private float moveLastY;
    private float[] marqueeA;
    private float[] marqueeB;

    private float[] textAt;
    private final StringBuilder textBuf = new StringBuilder();
    private int textCaret;
    private Mark textOriginal;
    private boolean textPushed;

    private static final int FINE_W = 156;
    private static final int FINE_ROW = 17;
    private static final int FINE_BAR_X = 14;
    private static final int FINE_BAR_W = 78;
    private static final String[] FINE_NAMES = {"H", "S", "V", "R", "G", "B"};
    private static final int[] FINE_MAX = {359, 100, 100, 255, 255, 255};
    private static final List<Mark> CLIPBOARD = new ArrayList<>();

    private boolean fineOpen;
    private int fineSlider = -1;
    private int clickMods;
    private boolean selectLock;
    private String timedStatus = "";
    private long statusSince;
    private boolean pasteMode;
    private float zoom = 1;
    private int panX;
    private int panY;
    private boolean panning;
    private double panLastX;
    private double panLastY;

    private int areaX;
    private int areaY;
    private int areaW;
    private int areaH;
    private int imgX;
    private int imgY;
    private int imgW;
    private int imgH;
    private GuiImages.Tex tex;
    private String texKey = "";
    private boolean texBusy;

    private Modal modal = Modal.NONE;
    private final List<GuiEventListener> modalWidgets = new ArrayList<>();
    private final List<Object[]> iconButtons = new ArrayList<>();
    private String rebinding;
    private EditBox nameBox;
    private String status = "";
    private int statusColor = GRAY;
    private int statusX = 4;

    public ScreenshotEditorScreen(Screen parent, Path file, Consumer<Path> onSaved) {
        super(Component.literal("Screenshot"));
        this.parent = parent;
        this.file = file;
        this.chatImageId = null;
        this.onSaved = onSaved;
        loadColor(keys.currentColor);
    }

    public ScreenshotEditorScreen(Screen parent, String chatImageId) {
        super(Component.literal("Picture"));
        this.parent = parent;
        this.file = null;
        this.chatImageId = chatImageId;
        this.onSaved = null;
    }

    private boolean editing() {
        return file != null;
    }

    private String baseName() {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private int color() {
        return 0xFF000000 | keys.currentColor;
    }

    @Override
    protected void init() {
        if (image == null && loadError == null) {
            Thread thread = new Thread(() -> {
                BufferedImage loaded = null;
                String error = null;
                try {
                    byte[] bytes = editing() ? Files.readAllBytes(file) : ChatImages.read(chatImageId);
                    if (bytes != null) {
                        loaded = ImageIO.read(new ByteArrayInputStream(bytes));
                    }
                    if (loaded == null) {
                        error = "Couldn't read this picture.";
                    }
                } catch (IOException | RuntimeException e) {
                    error = "Couldn't read this picture: " + e.getMessage();
                }
                BufferedImage finalLoaded = loaded;
                String finalError = error;
                Minecraft.getInstance().execute(() -> {
                    image = finalLoaded;
                    loadError = finalError;
                    loading = false;
                    if (image != null) {
                        viewX = 0;
                        viewY = 0;
                        viewW = image.getWidth();
                        viewH = image.getHeight();
                    }
                    rebuild();
                });
            }, "hearth-picture-load");
            thread.setDaemon(true);
            thread.start();
        }
        rebuild();
    }

    private <T extends GuiEventListener & Renderable> T addOurWidget(T widget) {
        return addRenderableWidget(widget);
    }

    private Button button(int x, int y, int w, int h, String label, Runnable action) {
        Button made = addOurWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, h).build());
        hintButtons.add(new Object[]{made, label});
        return made;
    }

    private static final Map<String, String> TIP_TEXT = new HashMap<>();

    static {
        TIP_TEXT.put("Pen", "Draws freehand lines with your color.");
        TIP_TEXT.put("Erase", "Rubs out the drawings you drag over.");
        TIP_TEXT.put("Fill", "Colors a whole patch of matching pixels at once.");
        TIP_TEXT.put("Pick", "Takes the color of the spot you click.");
        TIP_TEXT.put("Line", "Drag to draw a straight line.");
        TIP_TEXT.put("Box", "Drag to draw a rectangle.");
        TIP_TEXT.put("Circle", "Drag to draw a circle or oval.");
        TIP_TEXT.put("Text", "Click the picture, then type. \nPress Enter to finish.");
        TIP_TEXT.put("Select", "Click or drag around drawings to pick them. \nDrag to move. Ctrl or Lock adds more.");
        TIP_TEXT.put("Crop", "Drag the part you want to keep, then Apply Crop.");
        TIP_TEXT.put("Undo", "Takes back your last change.");
        TIP_TEXT.put("Redo", "Puts back what you undid.");
        TIP_TEXT.put("Fine tune", "Sliders for exact HSV and RGB values.");
        TIP_TEXT.put("Hide fine tune", "Closes the sliders.");
        TIP_TEXT.put("Copy", "Copies the selected drawings. (Ctrl+C)");
        TIP_TEXT.put("Cut", "Copies the selection, then removes it. (Ctrl+X)");
        TIP_TEXT.put("Paste", "Click the picture to place your copy. (Ctrl+V) \nShift+click places more.");
        TIP_TEXT.put("Cancel", "Stops pasting.");
        TIP_TEXT.put("Lock", "Every click adds to your selection, like holding Ctrl.");
        TIP_TEXT.put("Apply Crop", "Trims the picture to the area you marked.");
        TIP_TEXT.put("Reset Crop", "Brings back the whole picture.");
        TIP_TEXT.put("Delete", "Removes the selected drawings.");
        TIP_TEXT.put("Hue", "Shifts the color around the color wheel. \nShift for bigger steps, Ctrl for the biggest.");
        TIP_TEXT.put("Sat", "Makes the color stronger or grayer. \nShift for bigger steps, Ctrl for the biggest.");
        TIP_TEXT.put("Brt", "Makes the color lighter or darker. \nShift for bigger steps, Ctrl for the biggest.");
        TIP_TEXT.put("File...", "Open, save and share pictures.");
        TIP_TEXT.put("Controls", "Changes the keyboard shortcuts.");
        TIP_TEXT.put("Settings", "Turns editor options on or off.");
        TIP_TEXT.put("Send", "Sends this picture to a friend or chat.");
        TIP_TEXT.put("Back", "Leaves the editor.");
        TIP_TEXT.put("Save", "Saves this picture to your screenshots.");
        TIP_TEXT.put("Get file", "Saves this skin or cape file to your computer.");
    }

    private final List<Object[]> hintButtons = new ArrayList<>();

    private Button iconButton(int x, int y, int w, int h, String icon, String tip, Runnable action) {
        Button b = addOurWidget(Button.builder(Component.literal(""), btn -> action.run()).bounds(x, y, w, h).build());
        iconButtons.add(new Object[]{b, icon, tip});
        return b;
    }

    private Button modalButton(int x, int y, int w, String label, Runnable action) {
        Button b = Button.builder(Component.literal(label), pressed -> action.run()).bounds(x, y, w, 20).build();
        this.addWidget(b);
        modalWidgets.add(b);
        return b;
    }

    private int paletteTop() {
        return 26 + 2 * RING_OUT + 22 + 3 * (ROW + 2) + 4;
    }

    private void rebuild() {
        clearWidgets();
        this.setFocused(null);
        modalWidgets.clear();
        iconButtons.clear();
        hintButtons.clear();
        hexBox = null;
        nameBox = null;

        if (!editing()) {
            areaX = 4;
            areaY = 26;
            areaW = Math.max(60, this.width - 8);
            areaH = Math.max(60, this.height - areaY - 4);
            boolean skin = caldoris.hearth.social.ImageService.isSkin(ChatImages.read(chatImageId));
            Button save = button(4, 3, 44, 18, skin ? "Get file" : "Save", skin ? this::downloadSkin : this::saveChatPicture);
            Button copy = button(52, 3, 44, 18, "Copy", this::copyChatPicture);
            button(100, 3, 40, 18, "Back", this::onClose);
            save.active = image != null;
            copy.active = image != null;
            statusX = 148;
            return;
        }

        areaX = LEFT_W + 8;
        areaY = 26;
        areaW = Math.max(60, this.width - areaX - RIGHT_W - 8);
        areaH = Math.max(60, this.height - areaY - 4);

        button(4, 3, 44, 18, "File...", () -> openModal(Modal.FILE));
        button(52, 3, 54, 18, "Controls", () -> openModal(Modal.CONTROLS));
        button(110, 3, 54, 18, "Settings", () -> openModal(Modal.SETTINGS));
        button(168, 3, 40, 18, "Send", () -> {
            openSendList();
        }).active = image != null;
        button(212, 3, 40, 18, "Back", this::onClose);
        statusX = 4 + 254;

        int half = LEFT_W / 2 - 1;
        int rightColumn = 4 + LEFT_W / 2 + 1;
        Object[][] layout = {
                {Tool.PEN, "Pen", Tool.ERASER, "Erase"},
                {Tool.FILL, "Fill", Tool.PICK, "Pick"},
                {Tool.LINE, "Line", Tool.BOX, "Box"},
                {Tool.CIRCLE, "Circle", Tool.TEXT, "Text"},
                {Tool.SELECT, "Select", Tool.CROP, "Crop"}};
        int y = 26;
        for (Object[] row : layout) {
            for (int side = 0; side < 2; side++) {
                Tool t = (Tool) row[side * 2];
                String name = (String) row[side * 2 + 1];
                Button b = iconButton(side == 0 ? 4 : rightColumn, y, half, ROW, name, name, () -> chooseTool(t));
                b.active = tool != t;
            }
            y += PITCH;
        }
        Button undoB = iconButton(4, y, half, ROW, "Undo", "Undo", this::undo);
        undoB.active = !undoStack.isEmpty();
        Button redoB = iconButton(rightColumn, y, half, ROW, "Redo", "Redo", this::redo);
        redoB.active = !redoStack.isEmpty();
        y += PITCH;
        y += 3;
        button(4, y, LEFT_W, ROW, "Copy", this::copySelected).active = !selected.isEmpty();
        y += PITCH;
        button(4, y, LEFT_W, ROW, "Cut", this::cutSelected).active = !selected.isEmpty();
        y += PITCH;
        button(4, y, LEFT_W, ROW, pasteMode ? "Cancel" : "Paste", this::startPaste).active = !CLIPBOARD.isEmpty();
        y += PITCH + 3;
        button(4, y, LEFT_W, ROW, "Lock: " + (selectLock ? "On" : "Off"), () -> {
            selectLock = !selectLock;
            rebuild();
        });
        y += PITCH + 3;
        if (tool == Tool.CROP) {
            button(4, y, LEFT_W, ROW, "Apply Crop", this::applyCrop).active = cropDraftA != null && cropDraftB != null;
            y += PITCH;
            button(4, y, LEFT_W, ROW, "Reset Crop", () -> {
                viewX = 0;
                viewY = 0;
                viewW = image.getWidth();
                viewH = image.getHeight();
                cropDraftA = null;
                cropDraftB = null;
                texKey = "";
                rebuild();
            }).active = image != null && (viewW != image.getWidth() || viewH != image.getHeight());
        } else if (tool == Tool.SELECT) {
            button(4, y, LEFT_W, ROW, "Delete", this::deleteSelected).active = !selected.isEmpty();
        }
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            for (Object[] entry : iconButtons) {
                PixelIcons.draw(g, (Button) entry[0], (String) entry[1]);
            }
        });

        int rx = this.width - RIGHT_W - 4;
        pickerCx = rx + RIGHT_W / 2;
        pickerCy = 26 + RING_OUT;
        hexBox = new EditBox(this.font, rx, 26 + 2 * RING_OUT + 4, RIGHT_W - 17, 16, Component.literal("Hex"));
        hexBox.setMaxLength(7);
        hexBox.setValue(String.format("%06X", keys.currentColor & 0xFFFFFF));
        hexBox.setResponder(text -> {
            if (updatingHex) {
                return;
            }
            String clean = text.replace("#", "").trim();
            if (clean.length() == 6) {
                try {
                    setColor(Integer.parseInt(clean, 16));
                } catch (NumberFormatException ignored) {
                }
            }
        });
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(hexBox));
        addOurWidget(hexBox);
        String arrow = fineOpen ? "Hide fine tune" : "Fine tune";
        Button fine = iconButton(rx + RIGHT_W - 15, 26 + 2 * RING_OUT + 4, 15, 16, arrow, arrow, () -> {
            fineOpen = !fineOpen;
            rebuild();
        });
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            PixelIcons.draw(g, fine, arrow);
        });
        if (fineOpen) {
            for (int i = 0; i < 6; i++) {
                int index = i;
                int ry = fineSlidersTop() + i * FINE_ROW;
                button(fineLeft() + FINE_W - 33, ry, 14, 14, "-", () -> setFine(index, fineValue(index) - 1));
                button(fineLeft() + FINE_W - 17, ry, 14, 14, "+", () -> setFine(index, fineValue(index) + 1));
            }
        }
        EditBox sizeBox = new EditBox(this.font, rx + 30, paletteTop() + 3 * 14 + 4, RIGHT_W - 30, 16, Component.literal("Size"));
        sizeBox.setMaxLength(3);
        sizeBox.setValue(String.valueOf(brushSize));
        sizeBox.setResponder(text -> {
            try {
                brushSize = Math.max(1, Integer.parseInt(text.trim()));
            } catch (NumberFormatException ignored) {
            }
        });
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(sizeBox));
        addOurWidget(sizeBox);
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            g.text(this.font, "Size", rx, paletteTop() + 3 * 14 + 8, GRAY, false);
        });
        int satY = 26 + 2 * RING_OUT + 22;
        String[] names = {"Hue", "Sat", "Brt"};
        for (int i = 0; i < 3; i++) {
            int channel = i;
            button(rx, satY + i * (ROW + 2), RIGHT_W / 2 - 1, ROW, names[i] + "+", () -> adjustColor(channel, 1));
            button(rx + RIGHT_W / 2 + 1, satY + i * (ROW + 2), RIGHT_W / 2 - 1, ROW, names[i] + "-", () -> adjustColor(channel, -1));
        }

        if (modal != Modal.NONE) {
            buildModal();
        }
    }

    private void loadColor(int argb) {
        keys.currentColor = 0xFF000000 | argb;
        float[] hsb = Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
        hue = hsb[0];
        sat = hsb[1];
        val = hsb[2];
    }

    private void commitColor() {
        keys.palette[keys.selectedSlot] = keys.currentColor;
        settingsDirty = true;
        if (hexBox != null) {
            updatingHex = true;
            hexBox.setValue(String.format("%06X", keys.currentColor & 0xFFFFFF));
            updatingHex = false;
        }
    }

    private void setColor(int argb) {
        loadColor(argb);
        commitColor();
    }

    private void setHsv(float h, float s, float v) {
        hue = h;
        sat = Math.max(0, Math.min(1, s));
        val = Math.max(0, Math.min(1, v));
        keys.currentColor = 0xFF000000 | (Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
        commitColor();
    }

    private void saveSettingsIfDirty() {
        if (settingsDirty) {
            keys.save();
            settingsDirty = false;
        }
    }

    private void drawColorPicker(GuiGraphicsExtractor g) {
        int cx = pickerCx;
        int cy = pickerCy;
        for (int dy = -RING_OUT; dy <= RING_OUT; dy++) {
            for (int dx = -RING_OUT; dx <= RING_OUT; dx++) {
                double r = Math.hypot(dx, dy);
                if (r >= RING_IN && r <= RING_OUT) {
                    float h = (float) ((Math.atan2(dy, dx) / (2 * Math.PI) + 1.0) % 1.0);
                    g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, 0xFF000000 | (Color.HSBtoRGB(h, 1, 1) & 0xFFFFFF));
                }
            }
        }
        double angle = hue * 2 * Math.PI;
        marker(g, cx + (int) Math.round(Math.cos(angle) * (RING_IN + RING_OUT) / 2.0),
                cy + (int) Math.round(Math.sin(angle) * (RING_IN + RING_OUT) / 2.0));
        int sx0 = cx - SQUARE / 2;
        int sy0 = cy - SQUARE / 2;
        for (int y = 0; y < SQUARE; y++) {
            for (int x = 0; x < SQUARE; x++) {
                g.fill(sx0 + x, sy0 + y, sx0 + x + 1, sy0 + y + 1,
                        0xFF000000 | (Color.HSBtoRGB(hue, x / (float) (SQUARE - 1), 1 - y / (float) (SQUARE - 1)) & 0xFFFFFF));
            }
        }
        marker(g, sx0 + Math.round(sat * (SQUARE - 1)), sy0 + Math.round((1 - val) * (SQUARE - 1)));
        int rx = this.width - RIGHT_W - 4;
        int top = paletteTop();
        for (int i = 0; i < 15; i++) {
            int px = rx + (i % 5) * 14;
            int py = top + (i / 5) * 14;
            if (keys.palette[i] != 0) {
                g.fill(px, py, px + 12, py + 12, keys.palette[i]);
            } else {
                outline(g, px, py, 12, 12, 0x44FFFFFF);
            }
            if (i == keys.selectedSlot) {
                outline(g, px - 1, py - 1, 14, 14, WHITE);
            }
        }
    }

    private void marker(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFFFFFFFF);
        g.fill(x - 1, y - 1, x + 2, y + 2, keys.currentColor);
    }

    private void pickerPointer(double mx, double my) {
        if (drag == Drag.HUE) {
            float h = (float) ((Math.atan2(my - pickerCy, mx - pickerCx) / (2 * Math.PI) + 1.0) % 1.0);
            setHsv(h, sat, val);
        } else if (drag == Drag.SV) {
            float s = (float) ((mx - (pickerCx - SQUARE / 2.0)) / (SQUARE - 1));
            float v = 1 - (float) ((my - (pickerCy - SQUARE / 2.0)) / (SQUARE - 1));
            setHsv(hue, s, v);
        }
    }

    private boolean colorClick(double mx, double my) {
        double dist = Math.hypot(mx - pickerCx, my - pickerCy);
        if (dist >= RING_IN - 1 && dist <= RING_OUT + 2) {
            drag = Drag.HUE;
            pickerPointer(mx, my);
            return true;
        }
        if (Math.abs(mx - pickerCx) <= SQUARE / 2.0 + 1 && Math.abs(my - pickerCy) <= SQUARE / 2.0 + 1) {
            drag = Drag.SV;
            pickerPointer(mx, my);
            return true;
        }
        int rx = this.width - RIGHT_W - 4;
        for (int i = 0; i < 15; i++) {
            int cx = rx + (i % 5) * 14;
            int cy = paletteTop() + (i / 5) * 14;
            if (mx >= cx && mx < cx + 12 && my >= cy && my < cy + 12) {
                keys.selectedSlot = i;
                if (keys.palette[i] == 0) {
                    commitColor();
                } else {
                    loadColor(keys.palette[i]);
                    commitColor();
                }
                return true;
            }
        }
        return false;
    }

    private void adjustColor(int channel, int direction) {
        float step = (clickMods & (2 | 8)) != 0 ? 0.05F : (clickMods & 1) != 0 ? 0.025F : 0.01F;
        float delta = step * direction;
        setHsv(channel == 0 ? (hue + delta + 1) % 1 : hue, channel == 1 ? sat + delta : sat, channel == 2 ? val + delta : val);
    }

    private int fineLeft() {
        return this.width - RIGHT_W - 8 - FINE_W;
    }

    private int fineSlidersTop() {
        return 30;
    }

    private boolean inFinePanel(double mx, double my) {
        return fineOpen && editing() && mx >= fineLeft() && mx < fineLeft() + FINE_W && my >= 26 && my < 34 + 6 * FINE_ROW;
    }

    private int fineRowAt(double mx, double my) {
        if (!inFinePanel(mx, my) || my < fineSlidersTop()) {
            return -1;
        }
        int row = (int) ((my - fineSlidersTop()) / FINE_ROW);
        return row < 6 ? row : -1;
    }

    private int fineValue(int i) {
        switch (i) {
            case 0: return Math.round(hue * 360) % 360;
            case 1: return Math.round(sat * 100);
            case 2: return Math.round(val * 100);
            case 3: return (keys.currentColor >> 16) & 255;
            case 4: return (keys.currentColor >> 8) & 255;
            default: return keys.currentColor & 255;
        }
    }

    private void setFine(int i, int value) {
        if (i == 0) {
            setHsv(((value % 360) + 360) % 360 / 360.0F, sat, val);
        } else if (i == 1) {
            setHsv(hue, value / 100.0F, val);
        } else if (i == 2) {
            setHsv(hue, sat, value / 100.0F);
        } else {
            int clamped = Math.max(0, Math.min(255, value));
            int shift = (5 - i) * 8;
            setColor((keys.currentColor & ~(255 << shift)) | (clamped << shift));
        }
    }

    private void setFineFromMouse(int i, double mx) {
        double t = (mx - (fineLeft() + FINE_BAR_X)) / (FINE_BAR_W - 1);
        setFine(i, (int) Math.round(Math.max(0, Math.min(1, t)) * FINE_MAX[i]));
    }

    private void drawFinePanel(GuiGraphicsExtractor g) {
        if (!fineOpen) {
            return;
        }
        int x = fineLeft();
        SkinEditorScreen.roundedBox(g, x, 26, FINE_W, 8 + 6 * FINE_ROW, 0xB8313338);
        SkinEditorScreen.roundedFrame(g, x, 26, FINE_W, 8 + 6 * FINE_ROW, 0xCC1E1F22);
        int r = (keys.currentColor >> 16) & 255;
        int gr = (keys.currentColor >> 8) & 255;
        int b = keys.currentColor & 255;
        for (int i = 0; i < 6; i++) {
            int ry = fineSlidersTop() + i * FINE_ROW;
            g.text(this.font, FINE_NAMES[i], x + 4, ry + 3, WHITE, false);
            int bx = x + FINE_BAR_X;
            for (int px = 0; px < FINE_BAR_W; px++) {
                float t = px / (float) (FINE_BAR_W - 1);
                int color;
                switch (i) {
                    case 0: color = Color.HSBtoRGB(t, 1, 1); break;
                    case 1: color = Color.HSBtoRGB(hue, t, val); break;
                    case 2: color = Color.HSBtoRGB(hue, sat, t); break;
                    case 3: color = ((int) (t * 255) << 16) | (gr << 8) | b; break;
                    case 4: color = (r << 16) | ((int) (t * 255) << 8) | b; break;
                    default: color = (r << 16) | (gr << 8) | (int) (t * 255); break;
                }
                g.fill(bx + px, ry + 2, bx + px + 1, ry + 12, 0xFF000000 | (color & 0xFFFFFF));
            }
            int mark = bx + Math.round(fineValue(i) / (float) FINE_MAX[i] * (FINE_BAR_W - 1));
            g.fill(mark - 1, ry, mark + 2, ry + 14, 0xFF000000);
            g.fill(mark, ry + 1, mark + 1, ry + 13, 0xFFFFFFFF);
            String value = String.valueOf(fineValue(i));
            g.text(this.font, value, x + FINE_W - 38 - this.font.width(value), ry + 3, GRAY, false);
        }
    }

    private void copySelected() {
        if (!selected.isEmpty()) {
            CLIPBOARD.clear();
            CLIPBOARD.addAll(selected);
            status = "Copied " + CLIPBOARD.size() + (CLIPBOARD.size() == 1 ? " mark." : " marks.");
            statusColor = GREEN;
            rebuild();
        }
    }

    private void cutSelected() {
        copySelected();
        deleteSelected();
    }

    private void startPaste() {
        commitText();
        pasteMode = !pasteMode && !CLIPBOARD.isEmpty();
        status = pasteMode ? "Click where to paste (Esc cancels)." : "";
        statusColor = YELLOW;
        rebuild();
    }

    private void pasteAt(float px, float py) {
        float left = Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        for (Mark mark : CLIPBOARD) {
            float[] b = bounds(mark);
            left = Math.min(left, b[0]);
            top = Math.min(top, b[1]);
        }
        pushUndo();
        selected.clear();
        for (Mark mark : CLIPBOARD) {
            Mark copy = moved(mark, px - left, py - top);
            marks.add(copy);
            selected.add(copy);
        }
        tool = Tool.SELECT;
    }

    private void chooseTool(Tool next) {
        commitText();
        pasteMode = false;
        if (next != Tool.SELECT && !selectLock) {
            selected.clear();
        }
        cropDraftA = null;
        cropDraftB = null;
        if (next == Tool.PICK && tool != Tool.PICK) {
            toolBeforePick = tool;
        }
        tool = next;
        rebuild();
    }

    private void runAction(String id) {
        switch (id) {
            case "pen": chooseTool(Tool.PEN); break;
            case "eraser": chooseTool(Tool.ERASER); break;
            case "fill": chooseTool(Tool.FILL); break;
            case "pick": chooseTool(Tool.PICK); break;
            case "select": chooseTool(Tool.SELECT); break;
            case "line": chooseTool(Tool.LINE); break;
            case "box": chooseTool(Tool.BOX); break;
            case "circle": chooseTool(Tool.CIRCLE); break;
            case "text": chooseTool(Tool.TEXT); break;
            case "crop": chooseTool(Tool.CROP); break;
            default: {
            } break;
        }
    }

    private void layoutImage() {
        if (image == null) {
            return;
        }
        double scale = Math.min(areaW / (double) viewW, areaH / (double) viewH);
        imgW = Math.max(1, (int) Math.round(viewW * scale));
        imgH = Math.max(1, (int) Math.round(viewH * scale));
        imgW = Math.max(1, Math.round(imgW * zoom));
        imgH = Math.max(1, Math.round(imgH * zoom));
        imgX = areaX + (areaW - imgW) / 2 + panX;
        imgY = areaY + (areaH - imgH) / 2 + panY;
    }

    private float scaleGuiPerImage() {
        return imgW / (float) viewW;
    }

    private float toImageX(double screenX) {
        return viewX + (float) ((screenX - imgX) / imgW * viewW);
    }

    private float toImageY(double screenY) {
        return viewY + (float) ((screenY - imgY) / imgH * viewH);
    }

    private int toScreenX(float imageX) {
        return imgX + Math.round((imageX - viewX) * scaleGuiPerImage());
    }

    private int toScreenY(float imageY) {
        return imgY + Math.round((imageY - viewY) * scaleGuiPerImage());
    }

    private boolean overImage(double mx, double my) {
        return image != null && inArea(mx, my) && mx >= imgX && mx < imgX + imgW && my >= imgY && my < imgY + imgH;
    }

    private void expireStatus() {
        long now = System.currentTimeMillis();
        if (!status.equals(timedStatus)) {
            timedStatus = status;
            statusSince = now;
        }
        boolean waiting = statusColor == YELLOW && !(status.endsWith("(Esc cancels).") && !pasteMode);
        if (!waiting && (now - statusSince > 4000 || status.endsWith("(Esc cancels)."))) {
            status = "";
        }
    }

    private boolean inArea(double mx, double my) {
        return mx >= areaX && mx < areaX + areaW && my >= areaY && my < areaY + areaH && !inFinePanel(mx, my);
    }

    private Step markStep(List<Mark> snapshot) {
        return () -> {
            List<Mark> now = marks;
            marks = snapshot;
            return markStep(now);
        };
    }

    private void pushUndo() {
        undoStack.add(markStep(new ArrayList<>(marks)));
        redoStack.clear();
        if (undoStack.size() > 80) {
            undoStack.remove(0);
        }
    }

    private Step fillStep(int[] indexes, int[] colors) {
        return () -> {
            int w = image.getWidth();
            int[] now = new int[indexes.length];
            for (int i = 0; i < indexes.length; i++) {
                int x = indexes[i] % w;
                int y = indexes[i] / w;
                now[i] = image.getRGB(x, y);
                image.setRGB(x, y, colors[i]);
            }
            texKey = "";
            return fillStep(indexes, now);
        };
    }

    private void undo() {
        commitText();
        if (!undoStack.isEmpty()) {
            redoStack.add(undoStack.remove(undoStack.size() - 1).apply());
            selected.removeIf(m -> !marks.contains(m));
            rebuild();
        }
    }

    private void redo() {
        commitText();
        if (!redoStack.isEmpty()) {
            undoStack.add(redoStack.remove(redoStack.size() - 1).apply());
            selected.removeIf(m -> !marks.contains(m));
            rebuild();
        }
    }

    private float thicknessImage() {
        return brushSize / scaleGuiPerImage();
    }

    private void commit(Mark mark) {
        pushUndo();
        marks.add(mark);
        rebuild();
    }

    private void applyCrop() {
        if (cropDraftA == null || cropDraftB == null) {
            return;
        }
        int x0 = Math.max(0, Math.round(Math.min(cropDraftA[0], cropDraftB[0])));
        int y0 = Math.max(0, Math.round(Math.min(cropDraftA[1], cropDraftB[1])));
        int x1 = Math.min(image.getWidth(), Math.round(Math.max(cropDraftA[0], cropDraftB[0])));
        int y1 = Math.min(image.getHeight(), Math.round(Math.max(cropDraftA[1], cropDraftB[1])));
        if (x1 - x0 >= 8 && y1 - y0 >= 8) {
            viewX = x0;
            viewY = y0;
            viewW = x1 - x0;
            viewH = y1 - y0;
            texKey = "";
        }
        cropDraftA = null;
        cropDraftB = null;
        rebuild();
    }

    private static double distanceToSegment(float px, float py, float ax, float ay, float bx, float by) {
        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / lengthSquared));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    private float[] bounds(Mark mark) {
        List<float[]> p = mark.points();
        if (mark.kind() == 3) {
            float width = this.font.width(mark.text()) * mark.textSize() / 9.0F;
            return new float[]{p.get(0)[0], p.get(0)[1], p.get(0)[0] + width, p.get(0)[1] + mark.textSize()};
        }
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float y1 = -Float.MAX_VALUE;
        for (float[] point : p) {
            x0 = Math.min(x0, point[0]);
            y0 = Math.min(y0, point[1]);
            x1 = Math.max(x1, point[0]);
            y1 = Math.max(y1, point[1]);
        }
        float pad = mark.thickness() / 2;
        return new float[]{x0 - pad, y0 - pad, x1 + pad, y1 + pad};
    }

    private boolean markNear(Mark mark, float px, float py, float radius) {
        List<float[]> p = mark.points();
        switch (mark.kind()) {
            case 0: {
                for (int i = 0; i < p.size(); i++) {
                    float[] a = p.get(i);
                    float[] b = p.get(Math.min(i + 1, p.size() - 1));
                    if (distanceToSegment(px, py, a[0], a[1], b[0], b[1]) <= radius + mark.thickness() / 2) {
                        return true;
                    }
                }
                return false;
            }
            case 1: {
                float x0 = Math.min(p.get(0)[0], p.get(1)[0]);
                float x1 = Math.max(p.get(0)[0], p.get(1)[0]);
                float y0 = Math.min(p.get(0)[1], p.get(1)[1]);
                float y1 = Math.max(p.get(0)[1], p.get(1)[1]);
                return distanceToSegment(px, py, x0, y0, x1, y0) <= radius || distanceToSegment(px, py, x1, y0, x1, y1) <= radius
                        || distanceToSegment(px, py, x1, y1, x0, y1) <= radius || distanceToSegment(px, py, x0, y1, x0, y0) <= radius;
            }
            case 2: {
                float cx = (p.get(0)[0] + p.get(1)[0]) / 2;
                float cy = (p.get(0)[1] + p.get(1)[1]) / 2;
                float rx = Math.abs(p.get(1)[0] - p.get(0)[0]) / 2;
                float ry = Math.abs(p.get(1)[1] - p.get(0)[1]) / 2;
                if (rx < 1 || ry < 1) {
                    return Math.hypot(px - cx, py - cy) <= radius;
                }
                double d = Math.hypot((px - cx) / rx, (py - cy) / ry);
                return Math.abs(d - 1) * Math.min(rx, ry) <= radius;
            }
            default: {
                float[] b = bounds(mark);
                return px >= b[0] - radius && px <= b[2] + radius && py >= b[1] - radius && py <= b[3] + radius;
            }
        }
    }

    private Mark topMarkAt(float px, float py, float radius) {
        for (int i = marks.size() - 1; i >= 0; i--) {
            if (markNear(marks.get(i), px, py, radius)) {
                return marks.get(i);
            }
        }
        return null;
    }

    private void eraseAt(double mx, double my) {
        float px = toImageX(mx);
        float py = toImageY(my);
        float radius = 7.0F / scaleGuiPerImage();
        List<Mark> kept = new ArrayList<>();
        boolean removed = false;
        for (Mark mark : marks) {
            if (markNear(mark, px, py, radius)) {
                removed = true;
            } else {
                kept.add(mark);
            }
        }
        if (removed) {
            if (!erasePushed) {
                pushUndo();
                erasePushed = true;
            }
            marks = kept;
        }
    }

    private static boolean close(int a, int b, int tolerance) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) <= tolerance
                && Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) <= tolerance
                && Math.abs((a & 255) - (b & 255)) <= tolerance;
    }

    private void floodFill(float fx, float fy) {
        int w = image.getWidth();
        int h = image.getHeight();
        int startX = Math.max(0, Math.min(w - 1, (int) fx));
        int startY = Math.max(0, Math.min(h - 1, (int) fy));
        int seed = image.getRGB(startX, startY);
        int paint = color();
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        int head = 0;
        int tail = 0;
        int[] changed = new int[4096];
        int count = 0;
        queue[tail++] = startY * w + startX;
        seen[startY * w + startX] = true;
        while (head < tail) {
            int p = queue[head++];
            int px = p % w;
            int py = p / w;
            if (!close(image.getRGB(px, py), seed, FILL_TOLERANCE)) {
                continue;
            }
            if (count == changed.length) {
                changed = java.util.Arrays.copyOf(changed, count * 2);
            }
            changed[count++] = p;
            if (px > 0 && !seen[p - 1]) {
                seen[p - 1] = true;
                queue[tail++] = p - 1;
            }
            if (px < w - 1 && !seen[p + 1]) {
                seen[p + 1] = true;
                queue[tail++] = p + 1;
            }
            if (py > 0 && !seen[p - w]) {
                seen[p - w] = true;
                queue[tail++] = p - w;
            }
            if (py < h - 1 && !seen[p + w]) {
                seen[p + w] = true;
                queue[tail++] = p + w;
            }
        }
        if (count == 0) {
            return;
        }
        int[] indexes = java.util.Arrays.copyOf(changed, count);
        int[] before = new int[count];
        for (int i = 0; i < count; i++) {
            before[i] = image.getRGB(indexes[i] % w, indexes[i] / w);
            image.setRGB(indexes[i] % w, indexes[i] / w, paint);
        }
        undoStack.add(fillStep(indexes, before));
        redoStack.clear();
        texKey = "";
        rebuild();
    }

    private void pickAt(float px, float py) {
        Mark mark = topMarkAt(px, py, 4.0F / scaleGuiPerImage());
        int argb;
        if (mark != null) {
            argb = mark.color();
        } else {
            argb = image.getRGB(Math.max(0, Math.min(image.getWidth() - 1, (int) px)), Math.max(0, Math.min(image.getHeight() - 1, (int) py)));
        }
        setColor(argb);
        if (keys.pickerSwitchesBack) {
            tool = toolBeforePick;
        }
        rebuild();
    }

    private void deleteSelected() {
        if (selected.isEmpty()) {
            return;
        }
        pushUndo();
        marks.removeAll(selected);
        selected.clear();
        rebuild();
    }

    private Mark moved(Mark mark, float dx, float dy) {
        List<float[]> points = new ArrayList<>();
        for (float[] point : mark.points()) {
            points.add(new float[]{point[0] + dx, point[1] + dy});
        }
        return new Mark(mark.kind(), mark.color(), mark.thickness(), points, mark.text(), mark.textSize());
    }

    private void moveSelected(float dx, float dy) {
        for (int i = 0; i < selected.size(); i++) {
            Mark old = selected.get(i);
            int at = marks.indexOf(old);
            Mark now = moved(old, dx, dy);
            if (at >= 0) {
                marks.set(at, now);
            }
            selected.set(i, now);
        }
    }

    private void finishMarquee() {
        if (marqueeA != null && marqueeB != null) {
            float x0 = Math.min(marqueeA[0], marqueeB[0]);
            float y0 = Math.min(marqueeA[1], marqueeB[1]);
            float x1 = Math.max(marqueeA[0], marqueeB[0]);
            float y1 = Math.max(marqueeA[1], marqueeB[1]);
            if ((x1 - x0) * scaleGuiPerImage() >= 3 || (y1 - y0) * scaleGuiPerImage() >= 3) {
                for (Mark mark : marks) {
                    float[] b = bounds(mark);
                    if (b[2] >= x0 && b[0] <= x1 && b[3] >= y0 && b[1] <= y1 && !selected.contains(mark)) {
                        selected.add(mark);
                    }
                }
            }
        }
        marqueeA = null;
        marqueeB = null;
    }

    private void startText(float[] at, Mark original) {
        commitText();
        textBuf.setLength(0);
        textOriginal = null;
        textPushed = false;
        if (original != null) {
            pushUndo();
            marks.remove(original);
            textPushed = true;
            textOriginal = original;
            textBuf.append(original.text());
            textAt = new float[]{original.points().get(0)[0], original.points().get(0)[1]};
        } else {
            textAt = at;
        }
        textCaret = textBuf.length();
        selected.clear();
    }

    private void commitText() {
        if (textAt == null) {
            return;
        }
        String content = textBuf.toString().trim();
        if (!content.isEmpty()) {
            if (!textPushed) {
                pushUndo();
            }
            List<float[]> at = new ArrayList<>();
            at.add(textAt);
            marks.add(new Mark(3, color(), 0, at, content, 9.0F / scaleGuiPerImage()));
        }
        clearText();
        rebuild();
    }

    private void cancelText() {
        if (textAt == null) {
            return;
        }
        if (textOriginal != null) {
            marks.add(textOriginal);
            if (!undoStack.isEmpty()) {
                undoStack.remove(undoStack.size() - 1);
            }
        }
        clearText();
        rebuild();
    }

    private void clearText() {
        textAt = null;
        textOriginal = null;
        textPushed = false;
        textBuf.setLength(0);
        textCaret = 0;
    }

    private void insertText(String s) {
        for (int i = 0; i < s.length() && textBuf.length() < 120; i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127) {
                textBuf.insert(textCaret++, c);
            }
        }
    }

    private int[] textBoxOnScreen() {
        int sx = toScreenX(textAt[0]);
        int sy = toScreenY(textAt[1]);
        int width = Math.max(24, this.font.width(textBuf.toString()) + 4);
        return new int[]{sx - 2, sy - 2, sx + width, sy + 11};
    }

    private void dot(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        int half = size / 2;
        g.fill(x - half, y - half, x - half + size, y - half + size, color);
    }

    private void line(GuiGraphicsExtractor g, float ax, float ay, float bx, float by, int size, int color) {
        int ax2 = toScreenX(ax);
        int ay2 = toScreenY(ay);
        int bx2 = toScreenX(bx);
        int by2 = toScreenY(by);
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(bx2 - ax2, by2 - ay2) / Math.max(1, size / 2.0)));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            dot(g, Math.round(ax2 + (bx2 - ax2) * t), Math.round(ay2 + (by2 - ay2) * t), size, color);
        }
    }

    private void drawMark(GuiGraphicsExtractor g, Mark mark) {
        int size = Math.max(1, Math.round(mark.thickness() * scaleGuiPerImage()));
        List<float[]> p = mark.points();
        switch (mark.kind()) {
            case 0: {
                if (p.size() == 1) {
                    dot(g, toScreenX(p.get(0)[0]), toScreenY(p.get(0)[1]), size, mark.color());
                }
                for (int i = 0; i + 1 < p.size(); i++) {
                    line(g, p.get(i)[0], p.get(i)[1], p.get(i + 1)[0], p.get(i + 1)[1], size, mark.color());
                }
            } break;
            case 1: {
                float x0 = p.get(0)[0], y0 = p.get(0)[1], x1 = p.get(1)[0], y1 = p.get(1)[1];
                line(g, x0, y0, x1, y0, size, mark.color());
                line(g, x1, y0, x1, y1, size, mark.color());
                line(g, x1, y1, x0, y1, size, mark.color());
                line(g, x0, y1, x0, y0, size, mark.color());
            } break;
            case 2: {
                float cx = (p.get(0)[0] + p.get(1)[0]) / 2;
                float cy = (p.get(0)[1] + p.get(1)[1]) / 2;
                float rx = Math.abs(p.get(1)[0] - p.get(0)[0]) / 2;
                float ry = Math.abs(p.get(1)[1] - p.get(0)[1]) / 2;
                int segments = 96;
                for (int i = 0; i < segments; i++) {
                    double a0 = i * 2 * Math.PI / segments;
                    double a1 = (i + 1) * 2 * Math.PI / segments;
                    line(g, cx + (float) Math.cos(a0) * rx, cy + (float) Math.sin(a0) * ry,
                            cx + (float) Math.cos(a1) * rx, cy + (float) Math.sin(a1) * ry, size, mark.color());
                }
            } break;
            default: g.text(this.font, mark.text(), toScreenX(p.get(0)[0]), toScreenY(p.get(0)[1]), mark.color(), true); break;
        }
    }

    private Mark draftMark() {
        if (draft.isEmpty()) {
            return null;
        }
        int color = color();
        switch (tool) {
            case PEN: return new Mark(0, color, thicknessImage(), new ArrayList<>(draft), null, 0);
            case LINE: return draft.size() >= 2 ? new Mark(0, color, thicknessImage(), Compat.listOf(draft.get(0), draft.get(draft.size() - 1)), null, 0) : null;
            case BOX: return draft.size() >= 2 ? new Mark(1, color, thicknessImage(), Compat.listOf(draft.get(0), draft.get(draft.size() - 1)), null, 0) : null;
            case CIRCLE: return draft.size() >= 2 ? new Mark(2, color, thicknessImage(), Compat.listOf(draft.get(0), draft.get(draft.size() - 1)), null, 0) : null;
            default: return null;
        }
    }

    private void ensureTexture() {
        if (image == null || texBusy) {
            return;
        }
        int pw = GuiImages.pixels(imgW);
        int ph = GuiImages.pixels(imgH);
        String key = viewX + "," + viewY + "," + viewW + "," + viewH + "@" + pw + "x" + ph;
        if (key.equals(texKey)) {
            return;
        }
        texBusy = true;
        BufferedImage source = image;
        int sx = viewX, sy = viewY, sw = viewW, sh = viewH;
        Thread thread = new Thread(() -> {
            byte[] png = null;
            try {
                BufferedImage part = source.getSubimage(sx, sy, Math.min(sw, source.getWidth() - sx), Math.min(sh, source.getHeight() - sy));
                png = GuiImages.scaledPng(part, pw, ph);
            } catch (IOException | RuntimeException e) {
            }
            byte[] finalPng = png;
            Minecraft.getInstance().execute(() -> {
                GuiImages.Tex made = finalPng == null ? null : GuiImages.register(finalPng, pw, ph);
                if (made != null) {
                    GuiImages.release(tex);
                    tex = made;
                }
                texKey = key;
                texBusy = false;
            });
        }, "hearth-picture-scale");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (openSend && image != null && modal == Modal.NONE) {
            openSend = false;
            openSendList();
        }
        typingWish = false;
        expireStatus();
        if (textAt != null) {
            caldoris.hearth.client.TextInput.keepOn();
        }
        drawScreen(graphics, mouseX, mouseY, partialTick);
        drawTips(graphics, mouseX, mouseY);
        CursorHover.update(this, mouseX, mouseY, false, typingWish);
    }

    private void drawTips(GuiGraphicsExtractor g, int mx, int my) {
        for (Object[] entry : iconButtons) {
            Button b = (Button) entry[0];
            if (modalWidgets.isEmpty() && mx >= b.getX() && mx < b.getX() + b.getWidth() && my >= b.getY() && my < b.getY() + b.getHeight()) {
                caldoris.hearth.client.HomeStyle.tip(g, this.font, (String) entry[2], TIP_TEXT.get((String) entry[2]), mx, my, this.width, this.height);
            }
        }
        for (Object[] entry : hintButtons) {
            Button b = (Button) entry[0];
            String label = (String) entry[1];
            String key = label.startsWith("Lock:") ? "Lock" : label.endsWith("+") || label.endsWith("-") ? label.substring(0, label.length() - 1) : label;
            if (modalWidgets.isEmpty() && TIP_TEXT.containsKey(key) && mx >= b.getX() && mx < b.getX() + b.getWidth()
                    && my >= b.getY() && my < b.getY() + b.getHeight()) {
                caldoris.hearth.client.HomeStyle.tip(g, this.font, label, TIP_TEXT.get(key), mx, my, this.width, this.height);
            }
        }
    }

    private boolean typingWish;

    private void drawScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (editing()) {
            drawColorPicker(graphics);
        }
        outline(graphics, areaX - 1, areaY - 1, areaW + 2, areaH + 2, 0x66FFFFFF);
        if (!loading && image != null) {
            layoutImage();
            ensureTexture();
            boolean clipped = GuiImages.clipBegin(graphics, areaX, areaY, areaX + areaW, areaY + areaH);
            if (!GuiImages.draw(graphics, tex, imgX, imgY, imgW, imgH)) {
                graphics.fill(imgX, imgY, imgX + imgW, imgY + imgH, 0xFF222222);
                center(graphics, tex == null ? "Preparing the picture..." : "Can't show pictures here", imgY + imgH / 2 - 4, GRAY);
            }
            if (editing()) {
                drawEditing(graphics);
            }
            if (clipped) {
                GuiImages.clipEnd(graphics);
            }
        }
        drawFinePanel(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        typingWish = editing() && modal == Modal.NONE && (tool == Tool.TEXT || tool == Tool.SELECT) && overText(mouseX, mouseY);

        if (loading) {
            center(graphics, "Opening the picture...", this.height / 2, GRAY);
        } else if (image == null) {
            center(graphics, loadError == null ? "Couldn't read this picture." : loadError, this.height / 2, RED);
        }
        if (!status.isEmpty()) {
            graphics.text(this.font, status, statusX, 8, statusColor, true);
        }
    }

    private void drawEditing(GuiGraphicsExtractor graphics) {
        for (Mark mark : marks) {
            drawMark(graphics, mark);
        }
        Mark draftMark = draftMark();
        if (draftMark != null) {
            drawMark(graphics, draftMark);
        }
        for (Mark mark : selected) {
            float[] b = bounds(mark);
            int x0 = toScreenX(b[0]) - 2;
            int y0 = toScreenY(b[1]) - 2;
            int x1 = toScreenX(b[2]) + 2;
            int y1 = toScreenY(b[3]) + 2;
            outline(graphics, x0 - 1, y0 - 1, x1 - x0 + 2, y1 - y0 + 2, 0xFF000000);
            outline(graphics, x0, y0, x1 - x0, y1 - y0, WHITE);
        }
        if (marqueeA != null && marqueeB != null) {
            int x0 = toScreenX(Math.min(marqueeA[0], marqueeB[0]));
            int y0 = toScreenY(Math.min(marqueeA[1], marqueeB[1]));
            int x1 = toScreenX(Math.max(marqueeA[0], marqueeB[0]));
            int y1 = toScreenY(Math.max(marqueeA[1], marqueeB[1]));
            graphics.fill(x0, y0, x1, y1, 0x33FFFFFF);
            outline(graphics, x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0), WHITE);
        }
        if (textAt != null) {
            int[] box = textBoxOnScreen();
            outline(graphics, box[0], box[1], box[2] - box[0], box[3] - box[1], 0x99FFFFFF);
            int sx = toScreenX(textAt[0]);
            int sy = toScreenY(textAt[1]);
            String before = textBuf.substring(0, textCaret);
            graphics.text(this.font, textBuf.toString(), sx, sy, color(), true);
            if ((System.currentTimeMillis() / 500) % 2 == 0) {
                int caretX = sx + this.font.width(before);
                graphics.fill(caretX, sy - 1, caretX + 1, sy + 9, WHITE);
            }
        }
        if (tool == Tool.CROP && cropDraftA != null && cropDraftB != null) {
            int x0 = toScreenX(Math.min(cropDraftA[0], cropDraftB[0]));
            int y0 = toScreenY(Math.min(cropDraftA[1], cropDraftB[1]));
            int x1 = toScreenX(Math.max(cropDraftA[0], cropDraftB[0]));
            int y1 = toScreenY(Math.max(cropDraftA[1], cropDraftB[1]));
            graphics.fill(imgX, imgY, imgX + imgW, y0, 0x99000000);
            graphics.fill(imgX, y1, imgX + imgW, imgY + imgH, 0x99000000);
            graphics.fill(imgX, y0, x0, y1, 0x99000000);
            graphics.fill(x1, y0, imgX + imgW, y1, 0x99000000);
            outline(graphics, x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0), WHITE);
        }
    }

    private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void center(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.text(this.font, text, (this.width - this.font.width(text)) / 2, y, color, true);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        clickMods = event.modifiers();
        if (modal != Modal.NONE) {
            for (GuiEventListener widget : modalWidgets) {
                if (widget.mouseClicked(event, doubleClick)) {
                    this.setFocused(widget);
                    return true;
                }
            }
            return true;
        }
        if (textAt != null) {
            int[] box = textBoxOnScreen();
            if (editing() && event.button() == 0 && event.x() >= box[0] && event.x() < box[2] && event.y() >= box[1] && event.y() < box[3]) {
                textCaret = textBuf.length();
                return true;
            }
            commitText();
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (inFinePanel(event.x(), event.y())) {
            int row = fineRowAt(event.x(), event.y());
            if (event.button() == 0 && row >= 0 && event.x() >= fineLeft() + FINE_BAR_X - 2 && event.x() < fineLeft() + FINE_BAR_X + FINE_BAR_W + 2) {
                fineSlider = row;
                setFineFromMouse(row, event.x());
            }
            return true;
        }
        if (editing() && event.button() == 0 && colorClick(event.x(), event.y())) {
            return true;
        }
        if (image != null && inArea(event.x(), event.y()) && (event.button() == 1 || !editing() || !overImage(event.x(), event.y()))) {
            panning = true;
            panLastX = event.x();
            panLastY = event.y();
            if (event.button() == 0 && !selected.isEmpty() && !selectLock) {
                selected.clear();
                rebuild();
            }
            return true;
        }
        if (!editing() || image == null || event.button() != 0 || !overImage(event.x(), event.y())) {
            return false;
        }
        float px = toImageX(event.x());
        float py = toImageY(event.y());
        float reach = 6.0F / scaleGuiPerImage();
        if (pasteMode) {
            pasteAt(px, py);
            pasteMode = (event.modifiers() & 1) != 0;
            status = "";
            rebuild();
            return true;
        }
        switch (tool) {
            case TEXT: {
                Mark existing = topMarkAt(px, py, 2.0F / scaleGuiPerImage());
                if (existing != null && existing.kind() == 3) {
                    startText(null, existing);
                } else {
                    startText(new float[]{px, py}, null);
                }
            } break;
            case ERASER: {
                erasePushed = false;
                drawing = true;
                eraseAt(event.x(), event.y());
            } break;
            case FILL: floodFill(px, py); break;
            case PICK: pickAt(px, py); break;
            case SELECT: {
                boolean shift = selectLock || (event.modifiers() & (1 | 2 | 8)) != 0;
                boolean hadSelection = !selected.isEmpty();
                Mark hit = topMarkAt(px, py, reach);
                if (hit != null) {
                    if (shift) {
                        if (selected.contains(hit)) {
                            selected.remove(hit);
                        } else {
                            selected.add(hit);
                        }
                    } else if (!selected.contains(hit)) {
                        selected.clear();
                        selected.add(hit);
                    }
                    moving = selected.contains(hit);
                    moveStarted = false;
                    moveLastX = px;
                    moveLastY = py;
                    clickedText = hit.kind() == 3 && !shift ? hit : null;
                } else {
                    if (!shift) {
                        selected.clear();
                    }
                    marqueeA = new float[]{px, py};
                    marqueeB = new float[]{px, py};
                }
                if (hadSelection != !selected.isEmpty()) {
                    rebuild();
                }
            } break;
            case CROP: {
                cropDraftA = new float[]{px, py};
                cropDraftB = new float[]{px, py};
                drawing = true;
            } break;
            default: {
                draft.clear();
                draft.add(new float[]{px, py});
                drawing = true;
            } break;
        }
        return true;
    }

    private boolean overText(double mx, double my) {
        if (textAt != null) {
            int[] box = textBoxOnScreen();
            if (mx >= box[0] && mx < box[2] && my >= box[1] && my < box[3]) {
                return true;
            }
        }
        if (!overImage(mx, my)) {
            return false;
        }
        Mark mark = topMarkAt(toImageX(mx), toImageY(my), 2.0F / scaleGuiPerImage());
        return mark != null && mark.kind() == 3;
    }

    private float clampX(float v) {
        return Math.max(viewX, Math.min(viewX + viewW, v));
    }

    private float clampY(float v) {
        return Math.max(viewY, Math.min(viewY + viewH, v));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modal == Modal.NONE && verticalAmount != 0) {
            int row = fineRowAt(mouseX, mouseY);
            if (row >= 0) {
                setFine(row, fineValue(row) + (verticalAmount > 0 ? 1 : -1));
                return true;
            }
            if (image != null && inArea(mouseX, mouseY)) {
                float next = (float) Math.max(0.5, Math.min(12.0, zoom * Math.pow(1.12, (verticalAmount > 0 ? 1 : -1) * (keys.invertZoom ? -1 : 1))));
                double centerX = areaX + areaW / 2.0 + panX;
                double centerY = areaY + areaH / 2.0 + panY;
                panX += (int) Math.round((mouseX - centerX) * (1 - next / zoom));
                panY += (int) Math.round((mouseY - centerY) * (1 - next / zoom));
                zoom = next;
                return true;
            }
        }
        if (modal == Modal.SEND) {
            sendScroll = Math.max(0, sendScroll + (verticalAmount > 0 ? -1 : 1));
            rebuild();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (drag != Drag.NONE) {
            pickerPointer(event.x(), event.y());
            return true;
        }
        if (fineSlider >= 0) {
            setFineFromMouse(fineSlider, event.x());
            return true;
        }
        if (panning) {
            int dx = (int) (event.x() - panLastX);
            int dy = (int) (event.y() - panLastY);
            panX += dx;
            panY += dy;
            panLastX += dx;
            panLastY += dy;
            return true;
        }
        float px = clampX(toImageX(event.x()));
        float py = clampY(toImageY(event.y()));
        if (moving) {
            if (!moveStarted) {
                pushUndo();
                moveStarted = true;
            }
            moveSelected(px - moveLastX, py - moveLastY);
            moveLastX = px;
            moveLastY = py;
            return true;
        }
        if (marqueeA != null) {
            marqueeB = new float[]{px, py};
            return true;
        }
        if (!drawing) {
            return super.mouseDragged(event, dragX, dragY);
        }
        switch (tool) {
            case ERASER: eraseAt(event.x(), event.y()); break;
            case CROP: cropDraftB = new float[]{px, py}; break;
            case PEN: {
                float[] last = draft.get(draft.size() - 1);
                if (Math.hypot(px - last[0], py - last[1]) * scaleGuiPerImage() >= 1.0) {
                    draft.add(new float[]{px, py});
                }
            } break;
            default: {
                float ex = px;
                float ey = py;
                if (tool == Tool.LINE && keys.lineSnaps && !draft.isEmpty()) {
                    float dx = px - draft.get(0)[0];
                    float dy = py - draft.get(0)[1];
                    float ax = Math.abs(dx);
                    float ay = Math.abs(dy);
                    if (ax > 2 * ay) {
                        ey = draft.get(0)[1];
                    } else if (ay > 2 * ax) {
                        ex = draft.get(0)[0];
                    } else {
                        float len = Math.max(ax, ay);
                        ex = draft.get(0)[0] + Math.signum(dx) * len;
                        ey = draft.get(0)[1] + Math.signum(dy) * len;
                    }
                }
                if (draft.size() >= 2) {
                    draft.set(1, new float[]{ex, ey});
                } else {
                    draft.add(new float[]{ex, ey});
                }
            } break;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (fineSlider >= 0 || panning) {
            fineSlider = -1;
            panning = false;
            return true;
        }
        if (drag != Drag.NONE) {
            drag = Drag.NONE;
            return true;
        }
        if (moving) {
            moving = false;
            Mark text = clickedText;
            clickedText = null;
            if (text != null && !moveStarted && marks.contains(text)) {
                startText(null, text);
            }
            return true;
        }
        if (marqueeA != null) {
            finishMarquee();
            rebuild();
            return true;
        }
        if (!drawing) {
            return super.mouseReleased(event);
        }
        drawing = false;
        if (tool == Tool.CROP) {
            rebuild();
        } else if (tool != Tool.ERASER) {
            Mark mark = draftMark();
            draft.clear();
            if (mark != null && (tool == Tool.PEN || mark.points().size() >= 2)) {
                commit(mark);
            }
        } else {
            rebuild();
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean control = (event.modifiers() & (2 | 8)) != 0;
        boolean shift = (event.modifiers() & 1) != 0;
        if (rebinding != null) {
            if (key != 256) {
                keys.keys.put(rebinding, key);
                keys.save();
            }
            rebinding = null;
            rebuild();
            return true;
        }
        if (modal != Modal.NONE) {
            if (key == 256) {
                closeModal();
                return true;
            }
            if (key == 257 || key == 335) {
                if (modal == Modal.SAVE_AS && nameBox != null) {
                    save(true, nameBox.getValue());
                    return true;
                }
                if (modal == Modal.RENAME && nameBox != null) {
                    rename(nameBox.getValue());
                    return true;
                }
            }
            return super.keyPressed(event);
        }
        if (textAt != null) {
            switch (key) {
                case 256: cancelText(); break;
                case 257:
                case 335: commitText(); break;
                case 259: {
                    if (textCaret > 0) {
                        textBuf.deleteCharAt(--textCaret);
                    }
                } break;
                case 261: {
                    if (textCaret < textBuf.length()) {
                        textBuf.deleteCharAt(textCaret);
                    }
                } break;
                case 263: textCaret = Math.max(0, textCaret - 1); break;
                case 262: textCaret = Math.min(textBuf.length(), textCaret + 1); break;
                case 268: textCaret = 0; break;
                case 269: textCaret = textBuf.length(); break;
                default: {
                    if (control && key == 86) {
                        insertText(Minecraft.getInstance().keyboardHandler.getClipboard());
                    }
                } break;
            }
            return true;
        }
        if (this.getFocused() instanceof EditBox) {
            if (key == 256) {
                this.setFocused(null);
                return true;
            }
            return super.keyPressed(event);
        }
        if (key == 256) {
            if (pasteMode) {
                startPaste();
                return true;
            }
            if (!selected.isEmpty()) {
                selected.clear();
                rebuild();
                return true;
            }
            return super.keyPressed(event);
        }
        if (editing()) {
            if (control && key == 90) {
                if (shift) {
                    redo();
                } else {
                    undo();
                }
                return true;
            }
            if (control && key == 67) {
                copySelected();
                return true;
            }
            if (control && key == 88) {
                cutSelected();
                return true;
            }
            if (control && key == 86) {
                if (!pasteMode) {
                    startPaste();
                }
                return true;
            }
            if (control && key == 89) {
                redo();
                return true;
            }
            if ((key == 261 || key == 259) && tool == Tool.SELECT && !selected.isEmpty()) {
                deleteSelected();
                return true;
            }
            if (!control) {
                for (String[] action : ShotEditorSettings.ACTIONS) {
                    Integer bound = keys.keys.get(action[0]);
                    if (bound != null && bound == key) {
                        runAction(action[0]);
                        return true;
                    }
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (modal == Modal.NONE && textAt != null) {
            insertText(new String(Character.toChars(event.codepoint())));
            return true;
        }
        return super.charTyped(event);
    }

    private void openModal(Modal m) {
        commitText();
        modal = m;
        rebuild();
    }

    private void closeModal() {
        modal = Modal.NONE;
        rebinding = null;
        saveSettingsIfDirty();
        rebuild();
    }

    private void buildModal() {
        int boxW = 230;
        String title;
        int rows;
        switch (modal) {
            case FILE: {
                title = "File";
                rows = 5;
            } break;
            case CONTROLS: {
                title = "Controls";
                rows = ShotEditorSettings.ACTIONS.length + 1;
            } break;
            case SETTINGS: {
                title = "Settings";
                rows = 4;
            } break;
            case SEND: {
                title = "Send to...";
                rows = SEND_ROWS + 3;
            } break;
            case SAVE_AS: {
                title = "Save as a new screenshot";
                rows = 3;
            } break;
            case RENAME: {
                title = "Rename this screenshot";
                rows = 3;
            } break;
            case LEAVE: {
                title = "You have unsaved changes";
                rows = 4;
            } break;
            default: {
                title = "";
                rows = 0;
            } break;
        }
        int boxH = 34 + rows * 22 + 8;
        int bx = (this.width - boxW) / 2;
        int by = Math.max(4, (this.height - boxH) / 2);
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            g.fill(0, 0, this.width, this.height, 0x77000000);
            caldoris.hearth.client.HomeStyle.glass(g, bx, by, boxW, boxH);
            g.text(this.font, title, bx + (boxW - this.font.width(title)) / 2, by + 8, caldoris.hearth.client.HomeStyle.ACCENT, false);
            for (GuiEventListener widget : modalWidgets) {
                if (widget instanceof Button) {
                    caldoris.hearth.client.HomeStyle.button(g, this.font, (Button) widget, mx, my);
                }
            }
        });
        int y = by + 24;
        int w = boxW - 20;
        int x = bx + 10;
        switch (modal) {
            case FILE: {
                modalButton(x, y, w, "Save", () -> save(false, null)).active = image != null;
                modalButton(x, y + 22, w, "Save As...", () -> openModal(Modal.SAVE_AS)).active = image != null;
                modalButton(x, y + 44, w, "Copy", this::copyResult).active = image != null;
                modalButton(x, y + 66, w, "Rename...", () -> openModal(Modal.RENAME));
                modalButton(x, y + 88, w, "Close", this::closeModal);
            } break;
            case CONTROLS: {
                for (String[] action : ShotEditorSettings.ACTIONS) {
                    String id = action[0];
                    boolean waiting = id.equals(rebinding);
                    modalButton(x, y, w, action[1] + ": " + (waiting ? "press a key..." : EditorSettings.keyName(keys.keys.get(id))), () -> {
                        rebinding = id;
                        rebuild();
                    });
                    y += 22;
                }
                modalButton(x, y, w, "Done", this::closeModal);
            } break;
            case SETTINGS: {
                modalButton(x, y, w, "Picker returns to last tool: " + (keys.pickerSwitchesBack ? "On" : "Off"), () -> {
                    keys.pickerSwitchesBack = !keys.pickerSwitchesBack;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 22, w, "Lines snap straight or diagonal: " + (keys.lineSnaps ? "On" : "Off"), () -> {
                    keys.lineSnaps = !keys.lineSnaps;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 44, w, "Invert scroll zoom: " + (keys.invertZoom ? "On" : "Off"), () -> {
                    keys.invertZoom = !keys.invertZoom;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 66, w, "Done", this::closeModal);
            } break;
            case LEAVE: {
                modalButton(x, y, w, "Save changes", () -> save(false, null));
                modalButton(x, y + 22, w, "Save as a new file", () -> save(true, baseName()));
                modalButton(x, y + 44, w, "Discard changes", this::leave);
                modalButton(x, y + 66, w, "Keep editing", this::closeModal);
            } break;
            case SAVE_AS:
            case RENAME: {
                nameBox = new EditBox(this.font, x, y, w, 20, Component.literal("Name"));
                nameBox.setMaxLength(60);
                nameBox.setValue(baseName());
                addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
                addOurWidget(nameBox);
                modalWidgets.add(nameBox);
                this.setFocused(nameBox);
                nameBox.setFocused(true);
                if (modal == Modal.SAVE_AS) {
                    modalButton(x, y + 22, w, "Save", () -> save(true, nameBox.getValue()));
                } else {
                    modalButton(x, y + 22, w, "Rename", () -> rename(nameBox.getValue()));
                }
                modalButton(x, y + 44, w, "Cancel", this::closeModal);
            } break;
            case SEND: {
                EditBox search = new EditBox(this.font, x, y, w, 20, Component.literal("Search"));
                search.setHint(Component.literal("Search..."));
                search.setValue(sendSearch);
                search.setResponder(text -> {
                    sendSearch = text;
                    sendScroll = 0;
                    rebuild();
                });
                addRenderableOnly(caldoris.hearth.client.HomeStyle.field(search));
                addOurWidget(search);
                modalWidgets.add(search);
                this.setFocused(search);
                search.setFocused(true);
                List<SendTargets.Target> targets = SendTargets.matching(sendSearch);
                sendScroll = Math.max(0, Math.min(sendScroll, targets.size() - SEND_ROWS));
                for (int i = 0; i < SEND_ROWS && sendScroll + i < targets.size(); i++) {
                    SendTargets.Target target = targets.get(sendScroll + i);
                    modalButton(x, y + 24 + i * 22, w, target.label(), () -> send(target));
                }
                if (targets.isEmpty()) {
                    modalButton(x, y + 24, w, sendSearch.isEmpty() ? "No friends or chats yet" : "No matches", this::closeModal).active = false;
                }
                String cancel = targets.size() > SEND_ROWS ? "Cancel (scroll for more)" : "Cancel";
                modalButton(x, y + 24 + SEND_ROWS * 22, w, cancel, this::closeModal);
            } break;
            default: {
            } break;
        }
    }

    private void openSendList() {
        sendSearch = "";
        sendScroll = 0;
        openModal(Modal.SEND);
    }

    ScreenshotEditorScreen andSend() {
        openSend = true;
        return this;
    }

    private void send(SendTargets.Target target) {
        if (image == null) {
            return;
        }
        commitText();
        modal = Modal.NONE;
        try {
            Path folder = Files.createTempDirectory("hearth-send-");
            folder.toFile().deleteOnExit();
            Path temp = folder.resolve(file == null ? "screenshot.png" : file.getFileName().toString());
            ImageIO.write(renderResult(), "png", temp.toFile());
            temp.toFile().deleteOnExit();
            status = "Sending to " + target.label() + "...";
            statusColor = YELLOW;
            target.send(temp, delivered -> {
                status = delivered ? "Screenshot sent!" : "Couldn't send the screenshot.";
                statusColor = delivered ? GREEN : RED;
            });
        } catch (IOException | RuntimeException e) {
            status = "Couldn't send: " + e.getMessage();
            statusColor = RED;
        }
        rebuild();
    }

    public static void openFromChat(String name) {
        if (name == null || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return;
        }
        Path file = ImageTools.screenshotsDir().resolve(name);
        if (Files.isRegularFile(file)) {
            Minecraft.getInstance().setScreenAndShow(new ScreenshotEditorScreen(null, file, saved -> {
            }));
        }
    }

    private BufferedImage renderResult() {
        BufferedImage out = new BufferedImage(viewW, viewH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(image.getSubimage(viewX, viewY, viewW, viewH), 0, 0, null);
        g.translate(-viewX, -viewY);
        for (Mark mark : marks) {
            g.setColor(new Color(mark.color(), true));
            g.setStroke(new BasicStroke(Math.max(1.0F, mark.thickness()), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            List<float[]> p = mark.points();
            switch (mark.kind()) {
                case 0: {
                    if (p.size() == 1) {
                        float r = Math.max(1.0F, mark.thickness()) / 2;
                        g.fill(new java.awt.geom.Ellipse2D.Float(p.get(0)[0] - r, p.get(0)[1] - r, r * 2, r * 2));
                    }
                    for (int i = 0; i + 1 < p.size(); i++) {
                        g.draw(new java.awt.geom.Line2D.Float(p.get(i)[0], p.get(i)[1], p.get(i + 1)[0], p.get(i + 1)[1]));
                    }
                } break;
                case 1: g.draw(new java.awt.geom.Rectangle2D.Float(Math.min(p.get(0)[0], p.get(1)[0]), Math.min(p.get(0)[1], p.get(1)[1]),
                        Math.abs(p.get(1)[0] - p.get(0)[0]), Math.abs(p.get(1)[1] - p.get(0)[1]))); break;
                case 2: g.draw(new java.awt.geom.Ellipse2D.Float(Math.min(p.get(0)[0], p.get(1)[0]), Math.min(p.get(0)[1], p.get(1)[1]),
                        Math.abs(p.get(1)[0] - p.get(0)[0]), Math.abs(p.get(1)[1] - p.get(0)[1]))); break;
                default: {
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, Math.round(mark.textSize() * 1.1F))));
                    g.drawString(mark.text(), p.get(0)[0], p.get(0)[1] + mark.textSize());
                } break;
            }
        }
        g.dispose();
        return out;
    }

    private static String cleanName(String typed) {
        return typed == null ? "" : typed.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void save(boolean asNew, String typedName) {
        if (image == null || !editing()) {
            return;
        }
        commitText();
        String cleaned = cleanName(typedName);
        String base = cleaned.isEmpty() ? baseName() : cleaned;
        try {
            BufferedImage result = renderResult();
            Path target;
            if (asNew) {
                target = ImageTools.uniquePath(base, "png");
            } else {
                target = file.getParent().resolve(baseName() + ".png");
            }
            Files.createDirectories(target.getParent());
            ImageIO.write(result, "png", target.toFile());
            if (!asNew && !target.equals(file)) {
                Files.deleteIfExists(file);
            }
            saveSettingsIfDirty();
            if (onSaved != null) {
                onSaved.accept(target);
            }
            GuiImages.release(tex);
            tex = null;
            Minecraft.getInstance().setScreenAndShow(parent);
        } catch (IOException | RuntimeException e) {
            modal = Modal.NONE;
            status = "Couldn't save: " + e.getMessage();
            statusColor = RED;
            rebuild();
        }
    }

    private void rename(String typedName) {
        String base = cleanName(typedName);
        if (base.isEmpty()) {
            return;
        }
        String old = file.getFileName().toString();
        String extension = old.contains(".") ? old.substring(old.lastIndexOf('.')) : ".png";
        Path target = file.resolveSibling(base + extension);
        if (target.equals(file)) {
            closeModal();
            return;
        }
        try {
            if (Files.exists(target)) {
                modal = Modal.NONE;
                status = "Something is already called " + target.getFileName();
                statusColor = RED;
                rebuild();
                return;
            }
            Files.move(file, target);
            file = target;
            if (onSaved != null) {
                onSaved.accept(target);
            }
            modal = Modal.NONE;
            status = "Renamed to " + target.getFileName();
            statusColor = GREEN;
            rebuild();
        } catch (IOException e) {
            modal = Modal.NONE;
            status = "Couldn't rename: " + e.getMessage();
            statusColor = RED;
            rebuild();
        }
    }

    private void copyResult() {
        if (image == null) {
            return;
        }
        commitText();
        modal = Modal.NONE;
        try {
            Path temp = Files.createTempFile("hearth-copy-", ".png");
            ImageIO.write(renderResult(), "png", temp.toFile());
            temp.toFile().deleteOnExit();
            status = "Copying...";
            statusColor = YELLOW;
            ImageTools.copyImage(temp, message -> {
                status = message;
                statusColor = GREEN;
            });
        } catch (IOException | RuntimeException e) {
            status = "Couldn't copy: " + e.getMessage();
            statusColor = RED;
        }
        rebuild();
    }

    private void saveChatPicture() {
        byte[] bytes = ChatImages.read(chatImageId);
        if (bytes == null) {
            return;
        }
        try {
            Path saved = ImageTools.saveToScreenshots(bytes, "jpg");
            status = "Saved to your screenshots as " + saved.getFileName();
            statusColor = GREEN;
        } catch (IOException e) {
            status = "Couldn't save: " + e.getMessage();
            statusColor = RED;
        }
    }

    private void downloadSkin() {
        byte[] bytes = ChatImages.read(chatImageId);
        if (bytes == null) {
            return;
        }
        status = "Choose where to save the skin...";
        statusColor = YELLOW;
        Thread thread = new Thread(() -> {
            String result;
            int color = GREEN;
            try {
                String chosen = caldoris.hearth.util.FilePicker.save("Save file", "hearth.png");
                if (chosen == null) {
                    result = "";
                } else {
                    Path target = java.nio.file.Paths.get(chosen);
                    Files.write(target, bytes);
                    result = "Saved to " + target.getFileName();
                }
            } catch (Throwable t) {
                result = "Couldn't save: " + t.getMessage();
                color = RED;
            }
            String said = result;
            int saidColor = color;
            Minecraft.getInstance().execute(() -> {
                status = said;
                statusColor = saidColor;
            });
        }, "hearth-skin-download");
        thread.setDaemon(true);
        thread.start();
    }

    private void copyChatPicture() {
        status = "Copying...";
        statusColor = YELLOW;
        ImageTools.copyImage(ChatImages.path(chatImageId), message -> {
            status = message;
            statusColor = GREEN;
        });
    }

    private boolean changed() {
        if (!editing() || image == null) {
            return false;
        }
        return !undoStack.isEmpty() || textAt != null || viewW != image.getWidth() || viewH != image.getHeight();
    }

    @Override
    public void onClose() {
        if (editing() && changed() && modal == Modal.NONE) {
            commitText();
            openModal(Modal.LEAVE);
            return;
        }
        leave();
    }

    private void leave() {
        saveSettingsIfDirty();
        GuiCursor.setIBeam(false);
        GuiImages.release(tex);
        tex = null;
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
