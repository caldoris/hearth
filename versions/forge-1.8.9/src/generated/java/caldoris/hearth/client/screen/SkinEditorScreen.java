package caldoris.hearth.client.screen;


import caldoris.hearth.util.Compat;
import caldoris.hearth.client.CursorHover;
import caldoris.hearth.client.GuiImages;
import caldoris.hearth.skin.SkinModelRenderer;
import caldoris.hearth.client.CapeDraw;
import caldoris.hearth.skin.CapeService;
import caldoris.hearth.skin.SkinLibrary;
import caldoris.hearth.skin.SkinUploader;
import caldoris.hearth.skin.editor.EditorSettings;
import caldoris.hearth.skin.editor.EditorWorkspace;
import caldoris.hearth.skin.editor.ModelRaster;
import caldoris.hearth.skin.editor.PlayerGeometry;
import caldoris.hearth.skin.editor.PlayerGeometry.Box;
import caldoris.hearth.skin.editor.SkinDoc;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.EditBox;
import caldoris.hearth.compat.Renderable;
import caldoris.hearth.compat.GuiEventListener;
import caldoris.hearth.compat.Screen;
import caldoris.hearth.compat.KeyEvent;
import caldoris.hearth.compat.MouseButtonEvent;
import caldoris.hearth.compat.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.BitSet;
import java.util.List;
import java.util.Collections;
import caldoris.hearth.client.SendTargets;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

public class SkinEditorScreen extends Screen {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;
    private static final int ORANGE = 0xFF3F9595;
    private static final int OFF = 0xFF8A8A8A;
    private static final int LEFT_W = 62;
    private static final int RIGHT_W = 70;
    private static final int ROW = 16;
    private static final int PITCH = 17;

    private enum Tool {PENCIL, ERASER, FILL, PICKER, SELECT}

    private enum Drag {NONE, PAINT, ROTATE, PAN, SELECT, HUE, SV, SLIDER, FILE_PAINT, FILE_SELECT, FILE_MOVE, FILE_PAN, MOVE}

    private enum Modal {SEND, NONE, FILE, CONTROLS, SETTINGS, LIBRARY, SAVE_LIBRARY, REPLACE, PICK_SKIN, SKIN_MENU}

    private static final class Change {
        private final int doc;
        private final int index;
        private final int before;
        private final int after;

        public Change(int doc, int index, int before, int after) {
            this.doc = doc;
            this.index = index;
            this.before = before;
            this.after = after;
        }

        public int doc() { return doc; }

        public int index() { return index; }

        public int before() { return before; }

        public int after() { return after; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Change)) return false;
            Change that = (Change) o;
            return doc == that.doc && index == that.index && before == that.before && after == that.after;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { doc, index, before, after });
        }

        @Override
        public String toString() {
            return "Change[" + "doc=" + doc + ", " + "index=" + index + ", " + "before=" + before + ", " + "after=" + after + "]";
        }
    }

    private static final class Clip {
        private final int x;
        private final int y;
        private final int box;
        private final int face;
        private final int fx;
        private final int fy;
        private final int color;

        public Clip(int x, int y, int box, int face, int fx, int fy, int color) {
            this.x = x;
            this.y = y;
            this.box = box;
            this.face = face;
            this.fx = fx;
            this.fy = fy;
            this.color = color;
        }

        public int x() { return x; }

        public int y() { return y; }

        public int box() { return box; }

        public int face() { return face; }

        public int fx() { return fx; }

        public int fy() { return fy; }

        public int color() { return color; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Clip)) return false;
            Clip that = (Clip) o;
            return x == that.x && y == that.y && box == that.box && face == that.face && fx == that.fx && fy == that.fy && color == that.color;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { x, y, box, face, fx, fy, color });
        }

        @Override
        public String toString() {
            return "Clip[" + "x=" + x + ", " + "y=" + y + ", " + "box=" + box + ", " + "face=" + face + ", " + "fx=" + fx + ", " + "fy=" + fy + ", " + "color=" + color + "]";
        }
    }

    private static final class Area {
        private final int id;
        private final int x;
        private final int y;
        private final int w;
        private final int h;

        public Area(int id, int x, int y, int w, int h) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public int id() { return id; }

        public int x() { return x; }

        public int y() { return y; }

        public int w() { return w; }

        public int h() { return h; }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Area)) return false;
            Area that = (Area) o;
            return id == that.id && x == that.x && y == that.y && w == that.w && h == that.h;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, x, y, w, h });
        }

        @Override
        public String toString() {
            return "Area[" + "id=" + id + ", " + "x=" + x + ", " + "y=" + y + ", " + "w=" + w + ", " + "h=" + h + "]";
        }
    }

    private final Screen parent;
    private final EditorSettings cfg = EditorSettings.get();
    private final boolean capes;
    private boolean elytra;
    private byte[] playerSkin;
    private boolean playerSlim;
    private byte[] wornPng;
    private int wornStamp;
    private Area previewArea;
    private final List<SkinDoc> docs = new ArrayList<>();
    private int active = 0;
    private boolean loadingFirst = true;

    private final ModelRaster.View view = new ModelRaster.View();
    private ModelRaster raster;
    private int bufW;
    private int bufH;
    private boolean dirty = true;
    private GuiImages.Tex tex;
    private int vpX;
    private int vpY;
    private int vpW;
    private int vpH;
    private final List<Area> skinLabels = new ArrayList<>();
    private final List<Area> partAreas = new ArrayList<>();
    private final List<Area> layerAreas = new ArrayList<>();

    private Tool tool = Tool.PENCIL;
    private Tool toolBeforePicker = Tool.PENCIL;
    private boolean mirror;
    private final List<List<Change>> undo = new ArrayList<>();
    private final List<List<Change>> redo = new ArrayList<>();
    private List<Change> stroke;
    private Drag drag = Drag.NONE;
    private double lastMouseX;
    private double lastMouseY;
    private final BitSet sel = new BitSet();
    private BitSet selBase = new BitSet();
    private boolean selRemoving;
    private boolean outlineOnly;
    private int clickMods;
    private final Map<Integer, float[]> pixelHsb = new HashMap<>();
    private int[] selStart;
    private List<Clip> clipboard;
    private boolean clipWhole;
    private boolean pasteMode;
    private boolean selectLock;
    private String timedStatus = "";
    private long statusSince;
    private String sendSearch = "";
    private int sendScroll;
    private int moveFrom = -1;
    private int moveTo = -1;
    private boolean moveCopies;
    private static final int SEND_ROWS = 6;
    private static final Map<String, String> TOOL_TIPS = new HashMap<>();

    static {
        TOOL_TIPS.put("Pen", "Paints single pixels with your color. \nClick or drag over a skin.");
        TOOL_TIPS.put("Erase", "Makes pixels see-through. \nClick or drag over a skin.");
        TOOL_TIPS.put("Fill", "Colors a whole patch of matching pixels at once.");
        TOOL_TIPS.put("Pick", "Takes the color of the pixel you click.");
        TOOL_TIPS.put("Select", "Drag to select. Ctrl+drag adds more. \nDouble-click grabs a whole head, arm or leg. \n"
                + "Drag the selection to move it. Shift or another skin copies it. \nClick empty space to clear.");
        TOOL_TIPS.put("Undo", "Takes back your last change.");
        TOOL_TIPS.put("Redo", "Puts back what you undid.");
        TOOL_TIPS.put("Fine tune", "Sliders for exact HSV and RGB values.");
    }
    private final List<Object[]> hints = new ArrayList<>();

    private static final int FILE_GAP = 14;
    private int fileZoomOverride;
    private int filePanX;
    private int filePanY;
    private final GuiImages.Tex[] fileTex = new GuiImages.Tex[3];
    private final int[] fileTexStamp = new int[3];
    private int[] fileSelStart;
    private int fileLastX = -1;
    private int fileLastY = -1;
    private int fileGrabDoc;
    private int fileGrabX;
    private int fileGrabY;
    private int fileDropDoc = -1;
    private int fileDropX;
    private int fileDropY;
    private boolean settingsDirty;

    private float hue;
    private float sat;
    private float val;
    private EditBox hexBox;
    private boolean updatingHex;
    private int pickerCx;
    private int pickerCy;
    private static final int RING_OUT = 35;
    private static final int RING_IN = 28;
    private static final int SQUARE = 36;

    private boolean fineOpen;
    private int fineSlider = -1;
    private static volatile long lastShownMillis;

    public static boolean isShowing() {
        return System.currentTimeMillis() - lastShownMillis < 250;
    }

    private static final int FINE_HEAD = 6;
    private static final int FINE_W = 156;
    private static final int FINE_ROW = 17;
    private static final int FINE_BAR_X = 14;
    private static final int FINE_BAR_W = 78;
    private static final String[] FINE_NAMES = {"H", "S", "V", "R", "G", "B"};
    private static final int[] FINE_MAX = {359, 100, 100, 255, 255, 255};

    private Modal modal = Modal.NONE;
    private final List<GuiEventListener> modalWidgets = new ArrayList<>();
    private String rebinding;
    private EditBox nameBox;
    private SkinDoc pendingDoc;
    private Consumer<Integer> pickAction;
    private int saveIndex;
    private int menuDoc;
    private int menuX;
    private int menuY;
    private List<SkinLibrary.LibrarySkin> librarySkins;
    private boolean libraryLoading;
    private int libraryPage;
    private String status = "";
    private int statusColor = GRAY;
    private boolean busy;
    private long lastAutosave;
    private int savedHash;
    private Thread shutdownHook;

    public SkinEditorScreen(Screen parent) {
        this(parent, false);
    }

    SkinEditorScreen(Screen parent, boolean capes) {
        super(Component.literal(capes ? "Cape Editor" : "Skin Editor"));
        this.parent = parent;
        this.capes = capes;
        if (capes) {
            view.yaw = 180;
            loadPlayer();
        }
        loadColor(cfg.currentColor);
    }

    private boolean fileView() {
        return capes ? cfg.capeFileView : cfg.fileView;
    }

    private void setFileView(boolean on) {
        if (capes) {
            cfg.capeFileView = on;
        } else {
            cfg.fileView = on;
        }
    }

    private int sheetRows() {
        return capes ? 32 : 64;
    }

    private String noun() {
        return capes ? "cape" : "skin";
    }

    private void shapeDocs() {
        if (capes) {
            int shape = fileView() ? PlayerGeometry.SHEET : elytra ? PlayerGeometry.ELYTRA : PlayerGeometry.CAPE;
            for (SkinDoc doc : docs) {
                doc.shape = shape;
            }
        }
    }

    private void loadPlayer() {
        Thread thread = new Thread(() -> {
            try {
                CapeService.CurrentSkin current = CapeService.currentSkin();
                if (current != null) {
                    Minecraft.getInstance().execute(() -> {
                        playerSkin = current.png();
                        playerSlim = current.slim();
                    });
                }
            } catch (Exception e) {
                System.err.println("[Hearth] Couldn't load your skin for the cape preview: " + e);
            }
        }, "hearth-cape-preview");
        thread.setDaemon(true);
        thread.start();
    }

    private SkinDoc startingCape() {
        byte[] draft = caldoris.hearth.cape.Capes.draft();
        if (draft != null) {
            try {
                return SkinDoc.cape(draft, "My cape");
            } catch (IOException e) {
                System.err.println("[Hearth] Couldn't open your cape: " + e);
            }
        }
        return SkinDoc.blankCape("New Cape");
    }

    void addCape(byte[] png, String name) {
        try {
            modal = Modal.NONE;
            addDoc(SkinDoc.cape(png, name));
            say("Opened " + name + ".", GREEN);
        } catch (IOException e) {
            say("Couldn't open that cape: " + e.getMessage(), RED);
        }
    }

    private int workspaceHash() {
        int hash = active;
        for (SkinDoc doc : docs) {
            hash = 31 * hash + java.util.Arrays.hashCode(doc.pixels) + (doc.slim ? 1 : 0);
        }
        return hash;
    }

    @Override
    protected void init() {
        if (shutdownHook == null) {
            shutdownHook = new Thread(() -> EditorWorkspace.save(new ArrayList<>(docs), active, capes), "hearth-editor-exit-save");
            try {
                Runtime.getRuntime().addShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
            }
        }
        if (docs.isEmpty() && loadingFirst) {
            EditorWorkspace.Loaded saved = EditorWorkspace.load(capes);
            if (saved != null) {
                docs.addAll(saved.docs());
                active = saved.active();
                loadingFirst = false;
            } else if (capes) {
                docs.add(startingCape());
                loadingFirst = false;
            } else {
                Thread thread = new Thread(() -> {
                    SkinDoc first = null;
                    try {
                        CapeService.CurrentSkin current = CapeService.currentSkin();
                        if (current != null) {
                            first = SkinDoc.fromPng(current.png(), "Current Skin", current.slim());
                        }
                    } catch (Exception ignored) {
                    }
                    SkinDoc doc = first != null ? first : SkinDoc.blank("New Skin", false);
                    Minecraft.getInstance().execute(() -> {
                        if (docs.isEmpty()) {
                            docs.add(doc);
                        }
                        loadingFirst = false;
                        dirty = true;
                        rebuild();
                    });
                }, "hearth-editor-start");
                thread.setDaemon(true);
                thread.start();
            }
        }
        rebuild();
    }

    private <T extends GuiEventListener & Renderable> T addOurWidget(T widget) {
        return addRenderableWidget(widget);
    }

    private Button button(int x, int y, int w, int h, String label, Runnable action) {
        return addOurWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, h).build());
    }

    private Button iconButton(int x, int y, int w, int h, String icon, Runnable action) {
        Button b = addOurWidget(Button.builder(Component.literal(""), btn -> action.run()).bounds(x, y, w, h).build());
        iconButtons.add(new Object[]{b, icon, icon});
        return b;
    }

    private final List<Object[]> iconButtons = new ArrayList<>();

    private Button hint(Button b, String title, String text) {
        hints.add(new Object[]{b, title, text});
        return b;
    }

    private static final Map<String, String[]> ICONS = Compat.mapOf(
            "Fine tune", new String[]{
                    "....#",
                    "...##",
                    "..###",
                    ".####",
                    "#####",
                    ".####",
                    "..###",
                    "...##",
                    "....#"},
            "Hide fine tune", new String[]{
                    "#....",
                    "##...",
                    "###..",
                    "####.",
                    "#####",
                    "####.",
                    "###..",
                    "##...",
                    "#...."},
            "Pen", new String[]{
                    ".........+##",
                    "........#++.",
                    ".......+##+.",
                    "......#++#..",
                    ".....###+...",
                    "....####....",
                    "...####.....",
                    "..####......",
                    "..###.......",
                    "..##........",
                    "............",
                    "............"},
            "Erase", new String[]{
                    "......#####.",
                    ".....#####..",
                    "....#####...",
                    "...+++++....",
                    "..+++++.....",
                    ".+++++......",
                    "............",
                    "############"},
            "Fill", new String[]{
                    "...#####....",
                    "..#.....#...",
                    ".#.......#..",
                    ".#.......#..",
                    "###########.",
                    ".#########..",
                    ".#+++++++#..",
                    ".#+++++++#.#",
                    "..#+++++#..#",
                    "..#+++++#...",
                    "...#####...."},
            "Pick", new String[]{
                    "........##..",
                    ".......####.",
                    ".......####.",
                    "......####..",
                    ".....#####..",
                    "....###.....",
                    "...###......",
                    "..###.......",
                    ".###........",
                    ".##.........",
                    ".#.........."},
            "Select", new String[]{
                    "#.#.#.#.#..",
                    "...........",
                    "#.......#..",
                    "....#......",
                    "#...##..#..",
                    "....###....",
                    "#...####...",
                    "....#####..",
                    "#.#.###....",
                    "....#.##...",
                    "......##..."},
            "Undo", new String[]{
                    "..#.......",
                    ".##.......",
                    "#########.",
                    ".##....###",
                    "..#.....##",
                    "........##",
                    ".......###",
                    "..######..",
                    ".........."},
            "Redo", new String[]{
                    ".......#..",
                    ".......##.",
                    ".#########",
                    "###....##.",
                    "##.....#..",
                    "##........",
                    "###.......",
                    "..######..",
                    ".........."});

    private void drawButtonIcons(GuiGraphicsExtractor g, int from, int to) {
        for (int index = from; index < to && index < iconButtons.size(); index++) {
            Object[] entry = iconButtons.get(index);
            Button b = (Button) entry[0];
            String[] pic = ICONS.get((String) entry[1]);
            if (pic == null) {
                continue;
            }
            int color = b.active ? WHITE : 0xFF8C8C8C;
            int soft = 0xFF000000
                    | ((int) (((color >> 16) & 255) * 0.65) << 16)
                    | ((int) (((color >> 8) & 255) * 0.65) << 8)
                    | (int) ((color & 255) * 0.65);
            int minX = Integer.MAX_VALUE;
            int maxX = -1;
            int minY = Integer.MAX_VALUE;
            int maxY = -1;
            for (int r = 0; r < pic.length; r++) {
                for (int c = 0; c < pic[r].length(); c++) {
                    char ch = pic[r].charAt(c);
                    if (ch == '#' || ch == '+') {
                        minX = Math.min(minX, c);
                        maxX = Math.max(maxX, c);
                        minY = Math.min(minY, r);
                        maxY = Math.max(maxY, r);
                    }
                }
            }
            if (maxX < 0) {
                continue;
            }
            int ox = b.getX() + (b.getWidth() - (maxX - minX + 1)) / 2 - minX;
            int oy = b.getY() + (b.getHeight() - (maxY - minY + 1)) / 2 - minY;
            for (int r = 0; r < pic.length; r++) {
                for (int c = 0; c < pic[r].length(); c++) {
                    char ch = pic[r].charAt(c);
                    if (ch == '#' || ch == '+') {
                        g.fill(ox + c, oy + r, ox + c + 1, oy + r + 1, ch == '#' ? color : soft);
                    }
                }
            }
        }
    }

    private SkinDoc doc() {
        return docs.isEmpty() ? null : docs.get(Math.max(0, Math.min(active, docs.size() - 1)));
    }

    private void say(String message, int color) {
        status = message;
        statusColor = color;
    }

    private void rebuild() {
        clearWidgets();
        this.setFocused(null);
        modalWidgets.clear();
        iconButtons.clear();
        hints.clear();
        hexBox = null;
        nameBox = null;
        vpX = LEFT_W + 8;
        vpY = 26;
        vpW = Math.max(60, this.width - vpX - RIGHT_W - 8);
        vpH = Math.max(60, this.height - vpY - 4);
        if (capes) {
            docs.forEach(SkinDoc::clean);
        }
        shapeDocs();
        int row = capes ? 14 : ROW;
        int pitch = capes ? 15 : PITCH;
        int gap = capes ? 4 : 6;

        int x = 4;
        button(x, 3, 44, 18, "File...", () -> openModal(Modal.FILE));
        button(x + 48, 3, 54, 18, "Controls", () -> openModal(Modal.CONTROLS));
        button(x + 106, 3, 54, 18, "Settings", () -> openModal(Modal.SETTINGS));
        button(x + 164, 3, 40, 18, "Send", () -> {
            sendSearch = "";
            sendScroll = 0;
            openModal(Modal.SEND);
        }).active = !docs.isEmpty();
        button(x + 208, 3, 40, 18, "Back", this::onClose);

        int y = 26;
        List<Object[]> tools = new ArrayList<>();
        tools.add(new Object[]{"Pen", Tool.PENCIL});
        tools.add(new Object[]{"Erase", Tool.ERASER});
        tools.add(new Object[]{"Fill", Tool.FILL});
        tools.add(new Object[]{"Pick", Tool.PICKER});
        if (cfg.allowSelection) {
            tools.add(new Object[]{"Select", Tool.SELECT});
        }
        for (Object[] t : tools) {
            Tool tl = (Tool) t[1];
            Button b = iconButton(4, y, LEFT_W, row, (String) t[0], () -> chooseTool(tl));
            b.active = tool != tl;
            y += pitch;
        }
        y += gap;
        Button undoB = iconButton(4, y, LEFT_W / 2 - 1, row, "Undo", this::undo);
        undoB.active = !undo.isEmpty();
        Button redoB = iconButton(4 + LEFT_W / 2 + 1, y, LEFT_W / 2 - 1, row, "Redo", this::redo);
        redoB.active = !redo.isEmpty();
        final int iconsUpTo = iconButtons.size();
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            drawButtonIcons(g, 0, iconsUpTo);
        });
        y += pitch + gap;
        if (cfg.allowSelection) {
            hint(button(4, y, LEFT_W, row, "Copy", this::copySelection), "Copy (Ctrl+C)",
                    "Double-click with Select to grab a whole head, arm or leg first.").active = hasSelection();
            y += pitch;
            hint(button(4, y, LEFT_W, row, "Cut", this::cutSelection), "Cut (Ctrl+X)",
                    "Copies the selection, then erases it.").active = hasSelection();
            y += pitch;
            hint(button(4, y, LEFT_W, row, pasteMode ? "Cancel" : "Paste", this::startPaste), "Paste (Ctrl+V)",
                    "Move over a skin to preview, then click. Shift+click pastes again. Several faces go back to the same spots they came from.")
                    .active = clipboard != null;
            y += pitch;
            y += gap;
            hint(button(4, y, LEFT_W, row, "Lock: " + (selectLock ? "On" : "Off"), () -> {
                selectLock = !selectLock;
                rebuild();
            }), "Selection lock", "Every click and drag adds to your selection, like holding Ctrl. Click a selected pixel to take it out. Esc clears.");
            y += pitch;
            hint(button(4, y, LEFT_W, row, "Cover: " + (cfg.pasteClears ? "On" : "Off"), () -> {
                cfg.pasteClears = !cfg.pasteClears;
                settingsDirty = true;
                dirty = true;
                rebuild();
            }), "Cover with see-through", "On: see-through pixels you copied also clear whatever they land on. Off: only colored pixels are pasted.");
            y += pitch;
        }
        if (cfg.allowMirror && !capes) {
            hint(button(4, y, LEFT_W, row, "Mirror: " + (mirror ? "On" : "Off"), () -> {
                mirror = !mirror;
                rebuild();
            }), "Mirror", "Whatever you paint on one side is painted on the other side too.");
            y += pitch;
        }
        SkinDoc current = doc();
        if (current != null && !capes) {
            hint(button(4, y, LEFT_W, row, "Arms: " + (current.slim ? "Slim" : "Classic"), () -> {
                current.slim = !current.slim;
                dirty = true;
                rebuild();
            }), "Arms", "Switches this skin between wide (classic) and thin (slim) arms.");
        }

        if (capes) {
            int size = Math.max(24, Math.min(64, this.height - y - gap - 8));
            previewArea = new Area(0, 4 + (LEFT_W - Math.min(size, LEFT_W)) / 2, Math.min(y + gap + 4, this.height - size - 4),
                    Math.min(size, LEFT_W), size);
        }

        int rx = this.width - RIGHT_W - 4;
        pickerCx = rx + RIGHT_W / 2;
        pickerCy = 26 + RING_OUT;
        hexBox = new EditBox(this.font, rx, 26 + 2 * RING_OUT + 4, RIGHT_W - 17, 16, Component.literal("Hex"));
        hexBox.setMaxLength(7);
        hexBox.setValue(String.format("%06X", cfg.currentColor & 0xFFFFFF));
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
        iconButton(rx + RIGHT_W - 15, 26 + 2 * RING_OUT + 4, 15, 16, fineOpen ? "Hide fine tune" : "Fine tune", () -> {
            fineOpen = !fineOpen;
            rebuild();
        });
        final int arrowIndex = iconButtons.size() - 1;
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            drawButtonIcons(g, arrowIndex, arrowIndex + 1);
        });
        if (fineOpen) {
            for (int i = 0; i < 6; i++) {
                int index = i;
                int ry = fineSlidersTop() + i * FINE_ROW;
                button(fineLeft() + FINE_W - 33, ry, 14, 14, "-", () -> nudgeFine(index, -1));
                button(fineLeft() + FINE_W - 17, ry, 14, 14, "+", () -> nudgeFine(index, 1));
            }
        }
        int satY = 26 + 2 * RING_OUT + 22;
        hint(button(rx, satY, RIGHT_W / 2 - 1, ROW, "Hue+", () -> adjustColor(0, 1)), "Hue",
                "Shifts the color around the color wheel. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.");
        hint(button(rx + RIGHT_W / 2 + 1, satY, RIGHT_W / 2 - 1, ROW, "Hue-", () -> adjustColor(0, -1)), "Hue",
                "Shifts the color around the color wheel. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.");
        hint(button(rx, satY + ROW + 2, RIGHT_W / 2 - 1, ROW, "Sat+", () -> adjustColor(1, 1)), "Saturation",
                "Makes the color stronger or grayer. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.").active = cfg.allowSaturation;
        hint(button(rx + RIGHT_W / 2 + 1, satY + ROW + 2, RIGHT_W / 2 - 1, ROW, "Sat-", () -> adjustColor(1, -1)), "Saturation",
                "Makes the color stronger or grayer. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.").active = cfg.allowSaturation;
        hint(button(rx, satY + 2 * (ROW + 2), RIGHT_W / 2 - 1, ROW, "Brt+", () -> adjustColor(2, 1)), "Brightness",
                "Makes the color lighter or darker. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.");
        hint(button(rx + RIGHT_W / 2 + 1, satY + 2 * (ROW + 2), RIGHT_W / 2 - 1, ROW, "Brt-", () -> adjustColor(2, -1)), "Brightness",
                "Makes the color lighter or darker. \nChanges the selection if you have one, otherwise your color. \nShift for bigger steps, Ctrl for the biggest.");

        if (modal != Modal.NONE) {
            buildModal();
        }
    }

    private int paletteTop() {
        return 26 + 2 * RING_OUT + 22 + 3 * (ROW + 2) + 4;
    }

    private int layersTop() {
        return paletteTop() + 3 * 14 + 4;
    }

    private void chooseTool(Tool newTool) {
        pasteMode = false;
        if (newTool != tool) {
            if (!selectLock) {
                clearSelection();
            }
            dirty = true;
        }
        if (newTool == Tool.PICKER && tool != Tool.PICKER) {
            toolBeforePicker = tool;
        }
        tool = newTool;
        rebuild();
    }

    private void cycleLayers() {
        if (view.showBase && view.showOuter) {
            view.showOuter = false;
        } else if (view.showBase) {
            view.showBase = false;
            view.showOuter = true;
        } else {
            view.showBase = true;
            view.showOuter = true;
        }
        dirty = true;
    }

    private void removeDoc(int index) {
        if (docs.size() > 1 && index >= 0 && index < docs.size()) {
            docs.remove(index);
            active = Math.max(0, Math.min(active, docs.size() - 1));
            undo.clear();
            redo.clear();
            clearSelection();
            dirty = true;
            rebuild();
        }
    }

    private void loadColor(int argb) {
        cfg.currentColor = 0xFF000000 | argb;
        float[] hsb = Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
        hue = hsb[0];
        sat = hsb[1];
        val = hsb[2];
    }

    private void commitColor() {
        cfg.palette[cfg.selectedSlot] = cfg.currentColor;
        settingsDirty = true;
        if (hexBox != null) {
            updatingHex = true;
            hexBox.setValue(String.format("%06X", cfg.currentColor & 0xFFFFFF));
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
        cfg.currentColor = 0xFF000000 | (Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF);
        commitColor();
    }

    private int fineLeft() {
        return this.width - RIGHT_W - 4 - FINE_W - 5;
    }

    private int fineTop() {
        return 27;
    }

    private int fineBigRadius() {
        int available = this.height - fineTop() - FINE_HEAD - 6 * FINE_ROW - 4 - 16;
        int radius = Math.min(62, available / 2);
        return radius >= 40 ? radius : 0;
    }

    private int fineSlidersTop() {
        int big = fineBigRadius();
        return fineTop() + FINE_HEAD + (big > 0 ? 2 * big + 8 : 0);
    }

    private int fineHeight() {
        return fineSlidersTop() - fineTop() + 6 * FINE_ROW + 4;
    }

    private int wheelCx(boolean big) {
        return big ? fineLeft() + FINE_W / 2 : pickerCx;
    }

    private int wheelCy(boolean big) {
        return big ? fineTop() + FINE_HEAD + fineBigRadius() : pickerCy;
    }

    private int wheelOut(boolean big) {
        return big ? fineBigRadius() : RING_OUT;
    }

    private int wheelIn(boolean big) {
        return Math.round(wheelOut(big) * RING_IN / (float) RING_OUT);
    }

    private int wheelSquare(boolean big) {
        return Math.round(wheelOut(big) * SQUARE / (float) RING_OUT);
    }

    private boolean wheelBig;

    private final GuiImages.Tex[] wheelTex = new GuiImages.Tex[2];
    private final float[] wheelTexHue = {-1, -1};
    private final int[] wheelTexOut = {0, 0};

    private boolean drawWheelPicture(GuiGraphicsExtractor g, boolean big, int cx, int cy, int out, int in, int square) {
        int index = big ? 1 : 0;
        int size = 2 * out + 1;
        if (wheelTex[index] == null || wheelTexOut[index] != out || wheelTexHue[index] != hue) {
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int dx = x - out;
                    int dy = y - out;
                    double r = Math.hypot(dx, dy);
                    if (r >= in && r <= out) {
                        float h = (float) ((Math.atan2(dy, dx) / (2 * Math.PI) + 1.0) % 1.0);
                        pixels[y * size + x] = 0xFF000000 | (Color.HSBtoRGB(h, 1, 1) & 0xFFFFFF);
                    }
                }
            }
            int origin = out - square / 2;
            for (int y = 0; y < square; y++) {
                for (int x = 0; x < square; x++) {
                    pixels[(origin + y) * size + origin + x] = 0xFF000000
                            | (Color.HSBtoRGB(hue, x / (float) (square - 1), 1 - y / (float) (square - 1)) & 0xFFFFFF);
                }
            }
            GuiImages.Tex made = GuiImages.registerRaw(pixels, size, size);
            if (made == null) {
                try {
                    BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                    image.setRGB(0, 0, size, size, pixels, 0, size);
                    ByteArrayOutputStream png = new ByteArrayOutputStream();
                    ImageIO.write(image, "png", png);
                    made = GuiImages.register(png.toByteArray(), size, size);
                } catch (IOException | RuntimeException e) {
                    made = null;
                }
            }
            if (made == null) {
                return false;
            }
            GuiImages.release(wheelTex[index]);
            wheelTex[index] = made;
            wheelTexHue[index] = hue;
            wheelTexOut[index] = out;
        }
        return GuiImages.draw(g, wheelTex[index], cx - out, cy - out, size, size);
    }

    private boolean inFinePanel(double mx, double my) {
        return fineOpen && mx >= fineLeft() && mx < fineLeft() + FINE_W && my >= fineTop() && my < fineTop() + fineHeight();
    }

    private int fineValue(int i) {
        switch (i) {
            case 0: return Math.round(hue * 360) % 360;
            case 1: return Math.round(sat * 100);
            case 2: return Math.round(val * 100);
            case 3: return (cfg.currentColor >> 16) & 255;
            case 4: return (cfg.currentColor >> 8) & 255;
            default: return cfg.currentColor & 255;
        }
    }

    private void setFine(int i, int value) {
        if (i == 0) {
            setHsv(((value % 360) + 360) % 360 / 360.0F, sat, val);
        } else if (i == 1) {
            setHsv(hue, Math.max(0, Math.min(100, value)) / 100.0F, val);
        } else if (i == 2) {
            setHsv(hue, sat, Math.max(0, Math.min(100, value)) / 100.0F);
        } else {
            int clamped = Math.max(0, Math.min(255, value));
            int shift = (5 - i) * 8;
            setColor((cfg.currentColor & ~(255 << shift)) | (clamped << shift));
        }
    }

    private void nudgeFine(int i, int delta) {
        setFine(i, fineValue(i) + delta);
    }

    private void setFineFromMouse(int i, double mx) {
        double t = (mx - (fineLeft() + FINE_BAR_X)) / (FINE_BAR_W - 1);
        t = Math.max(0, Math.min(1, t));
        setFine(i, (int) Math.round(t * FINE_MAX[i]));
    }

    private int fineRowAt(double mx, double my) {
        if (!inFinePanel(mx, my)) {
            return -1;
        }
        int row = my < fineSlidersTop() ? -1 : (int) ((my - fineSlidersTop()) / FINE_ROW);
        return row >= 0 && row < 6 ? row : -1;
    }

    static void roundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int r = Math.min(3, Math.min(w, h) / 2);
        g.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = r - i;
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
    }

    static void roundedFrame(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int r = Math.min(3, Math.min(w, h) / 2);
        int outerR = r + 1;
        int middleFrom = y + r;
        int middleTo = y + h - r;
        g.fill(x - 1, middleFrom, x, middleTo, color);
        g.fill(x + w, middleFrom, x + w + 1, middleTo, color);
        for (int row = y - 1; row < middleFrom; row++) {
            int outerInset = outerR - (row - (y - 1));
            int u = row - y;
            int innerInset = u >= 0 ? r - u : -1;
            ringRow(g, x, w, row, outerInset, innerInset, color);
            ringRow(g, x, w, y + h - 1 - (row - y), outerInset, innerInset, color);
        }
    }

    private static void ringRow(GuiGraphicsExtractor g, int x, int w, int row, int outerInset, int innerInset, int color) {
        int outerLeft = x - 1 + Math.max(0, outerInset);
        int outerRight = x + w + 1 - Math.max(0, outerInset);
        if (innerInset < 0) {
            g.fill(outerLeft, row, outerRight, row + 1, color);
            return;
        }
        g.fill(outerLeft, row, x + Math.max(0, innerInset), row + 1, color);
        g.fill(x + w - Math.max(0, innerInset), row, outerRight, row + 1, color);
    }

    private void drawFinePanel(GuiGraphicsExtractor g) {
        if (!fineOpen) {
            return;
        }
        int x = fineLeft();
        int y = fineTop();
        roundedBox(g, x, y, FINE_W, fineHeight(), 0xB8313338);
        roundedFrame(g, x, y, FINE_W, fineHeight(), 0xCC1E1F22);
        if (fineBigRadius() > 0) {
            drawWheel(g, true);
        }
        int r = (cfg.currentColor >> 16) & 255;
        int gr = (cfg.currentColor >> 8) & 255;
        int b = cfg.currentColor & 255;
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

    private void adjustColor(int channel, int direction) {
        float step = (clickMods & (2 | 8)) != 0 ? 0.05F : (clickMods & 1) != 0 ? 0.025F : 0.01F;
        float delta = step * direction;
        if (sel.isEmpty()) {
            setHsv(channel == 0 ? (hue + delta + 1) % 1 : hue, channel == 1 ? sat + delta : sat, channel == 2 ? val + delta : val);
            return;
        }
        Map<Integer, Integer> changed = new HashMap<>();
        for (int bit = sel.nextSetBit(0); bit >= 0; bit = sel.nextSetBit(bit + 1)) {
            if (bit / 4096 >= docs.size()) {
                break;
            }
            int argb = docs.get(bit / 4096).pixels[bit % 4096];
            if ((argb >>> 24) == 0) {
                continue;
            }
            float[] hsb = pixelHsb.get(bit);
            if (hsb == null || Float.floatToIntBits(hsb[3]) != argb) {
                float[] read = Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
                hsb = new float[]{read[0], read[1], read[2], 0, read[1] > 0 ? 1 : 0};
                pixelHsb.put(bit, hsb);
            }
            if (channel != 2 && hsb[4] == 0) {
                continue;
            }
            if (channel == 0) {
                hsb[0] = (hsb[0] + delta + 1) % 1;
            } else if (channel == 1) {
                hsb[1] = Math.max(0, Math.min(1, hsb[1] + delta));
            } else {
                hsb[2] = Math.max(0, Math.min(1, hsb[2] + delta));
            }
            int out = (argb & 0xFF000000) | (Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]) & 0xFFFFFF);
            hsb[3] = Float.intBitsToFloat(out);
            changed.put(bit, out);
        }
        outlineOnly = true;
        dirty = true;
        beginStroke();
        for (Map.Entry<Integer, Integer> e : changed.entrySet()) {
            setPixel(e.getKey() / 4096, e.getKey() % 4096, e.getValue());
        }
        for (Map.Entry<Integer, Integer> e : changed.entrySet()) {
            record(e.getKey() / 4096, e.getKey() % 4096, e.getValue());
        }
        endStroke();
    }

    private void saveIfDirty() {
        if (settingsDirty) {
            cfg.save();
            settingsDirty = false;
        }
    }

    private void record(int docIndex, int index, int after) {
        SkinDoc d = docs.get(docIndex);
        int before = d.pixels[index];
        if (before == after) {
            return;
        }
        d.pixels[index] = after;
        if (stroke != null) {
            stroke.add(new Change(docIndex, index, before, after));
        }
        dirty = true;
    }

    private void setPixel(int docIndex, int index, int argb) {
        if (capes && !SkinDoc.onCape(index % 64, index / 64)) {
            return;
        }
        record(docIndex, index, argb);
        if (mirror && cfg.allowMirror) {
            int partner = PlayerGeometry.mirrorTable(docs.get(docIndex).slim)[index];
            if (partner >= 0 && partner != index) {
                record(docIndex, partner, argb);
            }
        }
    }

    private void beginStroke() {
        stroke = new ArrayList<>();
    }

    private void endStroke() {
        if (stroke != null && !stroke.isEmpty()) {
            undo.add(stroke);
            if (undo.size() > 200) {
                undo.remove(0);
            }
            redo.clear();
            rebuild();
        }
        stroke = null;
    }

    private void undo() {
        if (!undo.isEmpty()) {
            List<Change> changes = undo.remove(undo.size() - 1);
            for (int i = changes.size() - 1; i >= 0; i--) {
                Change c = changes.get(i);
                docs.get(c.doc()).pixels[c.index()] = c.before();
            }
            redo.add(changes);
            dirty = true;
            rebuild();
        }
    }

    private void redo() {
        if (!redo.isEmpty()) {
            List<Change> changes = redo.remove(redo.size() - 1);
            for (Change c : changes) {
                docs.get(c.doc()).pixels[c.index()] = c.after();
            }
            undo.add(changes);
            dirty = true;
            rebuild();
        }
    }

    private int[] faceRect(int code) {
        List<Box> boxes = docs.get(ModelRaster.docOf(code)).boxes();
        Box box = boxes.get(ModelRaster.boxOf(code));
        return box.rect(PlayerGeometry.Face.values()[ModelRaster.faceOf(code)]);
    }

    private void fill(int code) {
        fillRegion(ModelRaster.docOf(code), ModelRaster.pixelOf(code), faceRect(code));
    }

    private void fillRegion(int docIndex, int start, int[] r) {
        SkinDoc d = docs.get(docIndex);
        int target = d.pixels[start];
        int color = cfg.currentColor;
        if (target == color) {
            return;
        }
        boolean[] seen = new boolean[64 * 64];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(start);
        seen[start] = true;
        while (!queue.isEmpty()) {
            int p = queue.poll();
            setPixel(docIndex, p, color);
            int px = p % 64;
            int py = p / 64;
            int[][] around = {{px + 1, py}, {px - 1, py}, {px, py + 1}, {px, py - 1}};
            for (int[] n : around) {
                if (n[0] < r[0] || n[0] >= r[0] + r[2] || n[1] < r[1] || n[1] >= r[1] + r[3]) {
                    continue;
                }
                int q = n[1] * 64 + n[0];
                if (!seen[q] && d.pixels[q] == target) {
                    seen[q] = true;
                    queue.add(q);
                }
            }
        }
    }

    private void applyTool(int code) {
        if (!ModelRaster.isHit(code)) {
            return;
        }
        int docIndex = ModelRaster.docOf(code);
        if (docIndex >= docs.size()) {
            return;
        }
        active = docIndex;
        int pixel = ModelRaster.pixelOf(code);
        switch (tool) {
            case PENCIL: setPixel(docIndex, pixel, cfg.currentColor); break;
            case ERASER: setPixel(docIndex, pixel, 0); break;
            case FILL: fill(code); break;
            case PICKER: {
                int argb = docs.get(docIndex).pixels[pixel];
                if ((argb >>> 24) > 0) {
                    setColor(argb);
                    if (cfg.pickerSwitchesBack) {
                        tool = toolBeforePicker;
                    }
                    rebuild();
                }
            } break;
            default: {
            } break;
        }
    }

    private void updateSelection(int code) {
        if (selStart == null || !ModelRaster.isHit(code)) {
            return;
        }
        if (ModelRaster.docOf(code) != selStart[0] || ModelRaster.boxOf(code) != selStart[1] || ModelRaster.faceOf(code) != selStart[2]) {
            return;
        }
        int[] r = faceRect(code);
        int fx = ModelRaster.pixelOf(code) % 64 - r[0];
        int fy = ModelRaster.pixelOf(code) / 64 - r[1];
        selectArea(selStart[0], r[0] + Math.min(selStart[3], fx), r[1] + Math.min(selStart[4], fy),
                r[0] + Math.max(selStart[3], fx), r[1] + Math.max(selStart[4], fy));
    }

    private void selectArea(int doc, int x0, int y0, int x1, int y1) {
        sel.clear();
        sel.or(selBase);
        for (int y = y0; y <= y1; y++) {
            sel.set(doc * 4096 + y * 64 + x0, doc * 4096 + y * 64 + x1 + 1, !selRemoving);
        }
        outlineOnly = false;
        dirty = true;
    }

    private void clearSelection() {
        sel.clear();
        selStart = null;
        selRemoving = false;
        outlineOnly = false;
        pixelHsb.clear();
        dirty = true;
    }

    private void copySelection() {
        if (sel.isEmpty()) {
            return;
        }
        int doc = sel.nextSetBit(active * 4096);
        doc = doc >= 0 && doc / 4096 == active ? active : sel.nextSetBit(0) / 4096;
        if (doc >= docs.size()) {
            return;
        }
        int x0 = 63;
        int y0 = 63;
        int x1 = 0;
        int y1 = 0;
        int count = 0;
        for (int i = 0; i < 4096; i++) {
            if (sel.get(doc * 4096 + i)) {
                x0 = Math.min(x0, i % 64);
                y0 = Math.min(y0, i / 64);
                x1 = Math.max(x1, i % 64);
                y1 = Math.max(y1, i / 64);
                count++;
            }
        }
        clipboard = clipOf(doc);
        clipWhole = spansFaces(clipboard);
        say("Copied " + count + " pixels.", GREEN);
        rebuild();
    }

    private void cutSelection() {
        copySelection();
        deleteSelection();
    }

    private void deleteSelection() {
        if (sel.isEmpty()) {
            return;
        }
        beginStroke();
        for (int bit = sel.nextSetBit(0); bit >= 0; bit = sel.nextSetBit(bit + 1)) {
            if (bit / 4096 < docs.size()) {
                setPixel(bit / 4096, bit % 4096, 0);
            }
        }
        endStroke();
    }

    private void sendSkin(SendTargets.Target target) {
        SkinDoc current = doc();
        closeModal();
        if (current == null) {
            return;
        }
        if (capes) {
            sendCape(current, target);
            return;
        }
        try {
            ModelRaster shot = new ModelRaster(480, 640);
            shot.render(Collections.singletonList(current), new ModelRaster.View(), new BitSet());
            BufferedImage model = new BufferedImage(shot.width, shot.height, BufferedImage.TYPE_INT_ARGB);
            model.setRGB(0, 0, shot.width, shot.height, shot.color, 0, shot.width);
            BufferedImage picture = new BufferedImage(shot.width, shot.height, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D paint = picture.createGraphics();
            paint.setColor(new Color(0x2B2D31));
            paint.fillRect(0, 0, shot.width, shot.height);
            paint.drawImage(model, 0, 0, null);
            paint.dispose();
            BufferedImage file = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            file.setRGB(0, 0, 64, 64, current.pixels, 0, 64);
            Path folder = Files.createTempDirectory("hearth-send-");
            folder.toFile().deleteOnExit();
            String base = current.name.replaceAll("[\\\\/:*?\"<>|]", "_");
            Path first = folder.resolve(base + " model.png");
            Path second = folder.resolve(base + ".png");
            ImageIO.write(picture, "png", first.toFile());
            ImageIO.write(file, "png", second.toFile());
            first.toFile().deleteOnExit();
            second.toFile().deleteOnExit();
            say("Sending to " + target.label() + "...", YELLOW);
            target.send(first, sent -> {
                if (!sent) {
                    Minecraft.getInstance().execute(() -> say("Couldn't send the skin.", RED));
                    return;
                }
                target.send(second, done -> Minecraft.getInstance().execute(
                        () -> say(done ? "Skin sent!" : "Couldn't send the skin file.", done ? GREEN : RED)));
            });
        } catch (IOException | RuntimeException e) {
            say("Couldn't send: " + e.getMessage(), RED);
        }
    }

    private Path capePicture(SkinDoc current, int shape, Path file) throws IOException {
        SkinDoc copy = new SkinDoc(current.name, false);
        System.arraycopy(current.pixels, 0, copy.pixels, 0, copy.pixels.length);
        copy.shape = shape;
        ModelRaster shot = new ModelRaster(480, 480);
        ModelRaster.View angle = new ModelRaster.View();
        angle.yaw = 160;
        shot.render(Collections.singletonList(copy), angle, new BitSet());
        BufferedImage model = new BufferedImage(shot.width, shot.height, BufferedImage.TYPE_INT_ARGB);
        model.setRGB(0, 0, shot.width, shot.height, shot.color, 0, shot.width);
        BufferedImage picture = new BufferedImage(shot.width, shot.height, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D paint = picture.createGraphics();
        paint.setColor(new Color(0x2B2D31));
        paint.fillRect(0, 0, shot.width, shot.height);
        paint.drawImage(model, 0, 0, null);
        paint.dispose();
        ImageIO.write(picture, "png", file.toFile());
        file.toFile().deleteOnExit();
        return file;
    }

    private void sendCape(SkinDoc current, SendTargets.Target target) {
        try {
            Path folder = Files.createTempDirectory("hearth-send-");
            folder.toFile().deleteOnExit();
            String base = current.name.replaceAll("[\\\\/:*?\"<>|]", "_");
            Path first = capePicture(current, PlayerGeometry.CAPE, folder.resolve(base + " cape.png"));
            Path second = capePicture(current, PlayerGeometry.ELYTRA, folder.resolve(base + " elytra.png"));
            Path third = folder.resolve(base + ".png");
            Files.write(third, current.capePng());
            third.toFile().deleteOnExit();
            say("Sending to " + target.label() + "...", YELLOW);
            target.send(first, sent -> {
                if (!sent) {
                    Minecraft.getInstance().execute(() -> say("Couldn't send the cape.", RED));
                    return;
                }
                target.send(second, again -> target.send(third, done -> Minecraft.getInstance().execute(
                        () -> say(done ? "Cape sent!" : "Couldn't send the cape file.", done ? GREEN : RED))));
            });
        } catch (IOException | RuntimeException e) {
            say("Couldn't send: " + e.getMessage(), RED);
        }
    }

    private List<Clip> clipOf(int doc) {
        int minX = 63;
        int minY = 63;
        for (int bit = sel.nextSetBit(doc * 4096); bit >= 0 && bit < (doc + 1) * 4096; bit = sel.nextSetBit(bit + 1)) {
            minX = Math.min(minX, bit % 64);
            minY = Math.min(minY, (bit % 4096) / 64);
        }
        List<Clip> clip = new ArrayList<>();
        for (int bit = sel.nextSetBit(doc * 4096); bit >= 0 && bit < (doc + 1) * 4096; bit = sel.nextSetBit(bit + 1)) {
            int x = bit % 64;
            int y = (bit % 4096) / 64;
            int[] at = locate(docs.get(doc), y * 64 + x);
            clip.add(new Clip(x - minX, y - minY, at == null ? -1 : at[0], at == null ? 0 : at[1],
                    at == null ? x : at[2], at == null ? y : at[3], docs.get(doc).pixels[y * 64 + x]));
        }
        return clip;
    }

    private static boolean spansFaces(List<Clip> clip) {
        for (Clip c : clip) {
            if (c.box() != clip.get(0).box() || c.face() != clip.get(0).face()) {
                return true;
            }
        }
        return false;
    }

    private Map<Integer, Integer> moveWrites() {
        int from = ModelRaster.docOf(moveFrom);
        if (!ModelRaster.isHit(moveTo) || moveTo == moveFrom || from >= docs.size()) {
            return new LinkedHashMap<>();
        }
        int to = ModelRaster.docOf(moveTo);
        List<Clip> clip = clipOf(from);
        boolean whole = spansFaces(clip);
        if (clip.isEmpty() || (whole && to == from)) {
            return new LinkedHashMap<>();
        }
        int minX = 63;
        int minY = 63;
        for (int bit = sel.nextSetBit(from * 4096); bit >= 0 && bit < (from + 1) * 4096; bit = sel.nextSetBit(bit + 1)) {
            minX = Math.min(minX, bit % 64);
            minY = Math.min(minY, (bit % 4096) / 64);
        }
        int grab = ModelRaster.pixelOf(moveFrom);
        int drop = ModelRaster.pixelOf(moveTo);
        List<Clip> keep = clipboard;
        boolean keepWhole = clipWhole;
        clipboard = clip;
        clipWhole = whole;
        Map<Integer, Integer> writes = pasteWrites(to, drop % 64 - (grab % 64 - minX), drop / 64 - (grab / 64 - minY), faceRect(moveTo));
        clipboard = keep;
        clipWhole = keepWhole;
        return writes;
    }

    private void finishMove(boolean shift) {
        Map<Integer, Integer> writes = moveWrites();
        dirty = true;
        if (writes.isEmpty()) {
            return;
        }
        int from = ModelRaster.docOf(moveFrom);
        int to = ModelRaster.docOf(moveTo);
        boolean copy = shift || to != from;
        beginStroke();
        if (!copy) {
            for (int bit = sel.nextSetBit(from * 4096); bit >= 0 && bit < (from + 1) * 4096; bit = sel.nextSetBit(bit + 1)) {
                setPixel(from, bit % 4096, 0);
            }
        }
        for (Map.Entry<Integer, Integer> write : writes.entrySet()) {
            setPixel(to, write.getKey(), write.getValue());
        }
        endStroke();
        sel.clear();
        for (int pixel : writes.keySet()) {
            sel.set(to * 4096 + pixel);
        }
        pixelHsb.clear();
        active = to;
        say(copy ? "Copied." : "Moved.", GREEN);
        rebuild();
    }

    private void startPaste() {
        if (pasteMode) {
            pasteMode = false;
        } else if (clipboard != null) {
            pasteMode = true;
            say(clipWhole ? "Click a skin to paste onto the same spots (Esc cancels)." : "Click where to paste (Esc cancels).", YELLOW);
        } else {
            return;
        }
        dirty = true;
        rebuild();
    }

    private static int[] locate(SkinDoc skin, int pixel) {
        List<Box> boxes = skin.boxes();
        int x = pixel % 64;
        int y = pixel / 64;
        for (int b = 0; b < boxes.size(); b++) {
            for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                int[] r = boxes.get(b).rect(face);
                if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
                    return new int[]{b, face.ordinal(), x - r[0], y - r[1]};
                }
            }
        }
        return null;
    }

    private Map<Integer, Integer> pasteWrites(int doc, int tx, int ty, int[] bounds) {
        Map<Integer, Integer> writes = new LinkedHashMap<>();
        if (clipboard == null || doc >= docs.size()) {
            return writes;
        }
        List<Box> boxes = docs.get(doc).boxes();
        for (Clip c : clipboard) {
            if ((c.color() >>> 24) == 0 && !cfg.pasteClears) {
                continue;
            }
            int x = tx + c.x();
            int y = ty + c.y();
            int[] r = bounds;
            if (clipWhole) {
                r = c.box() < 0 ? null : boxes.get(c.box()).rect(PlayerGeometry.Face.values()[c.face()]);
                if (r != null && (c.fx() >= r[2] || c.fy() >= r[3])) {
                    continue;
                }
                x = (r == null ? 0 : r[0]) + c.fx();
                y = (r == null ? 0 : r[1]) + c.fy();
            }
            if (x < 0 || x > 63 || y < 0 || y > 63
                    || (r != null && (x < r[0] || x >= r[0] + r[2] || y < r[1] || y >= r[1] + r[3]))) {
                continue;
            }
            writes.put(y * 64 + x, c.color());
        }
        return writes;
    }

    private void paste(int doc, Map<Integer, Integer> writes) {
        beginStroke();
        for (Map.Entry<Integer, Integer> write : writes.entrySet()) {
            setPixel(doc, write.getKey(), write.getValue());
        }
        endStroke();
        active = doc;
        dirty = true;
    }

    private void pasteAt(int code) {
        if (ModelRaster.isHit(code)) {
            int doc = ModelRaster.docOf(code);
            int pixel = ModelRaster.pixelOf(code);
            paste(doc, pasteWrites(doc, pixel % 64, pixel / 64, faceRect(code)));
        }
    }

    private int[] applyPreview(int doc, Map<Integer, Integer> writes) {
        if (writes.isEmpty()) {
            return null;
        }
        int[] pixels = docs.get(doc).pixels;
        int[] before = pixels.clone();
        for (Map.Entry<Integer, Integer> write : writes.entrySet()) {
            pixels[write.getKey()] = write.getValue();
        }
        return before;
    }

    private void endPreview(int doc, int[] before) {
        if (before != null) {
            System.arraycopy(before, 0, docs.get(doc).pixels, 0, before.length);
        }
    }

    private void selectPart(int doc, int pixel, boolean add) {
        int[] at = locate(docs.get(doc), pixel);
        if (at == null) {
            return;
        }
        List<Box> boxes = docs.get(doc).boxes();
        if (!add) {
            sel.clear();
        }
        for (Box box : boxes) {
            if (box.part() != boxes.get(at[0]).part() || (!fileView() && !(box.outer() ? view.showOuter : view.showBase))) {
                continue;
            }
            for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                int[] r = box.rect(face);
                for (int y = r[1]; y < r[1] + r[3]; y++) {
                    sel.set(doc * 4096 + y * 64 + r[0], doc * 4096 + y * 64 + r[0] + r[2]);
                }
            }
        }
        active = doc;
        selStart = null;
        fileSelStart = null;
        selRemoving = false;
        outlineOnly = false;
        pixelHsb.clear();
        dirty = true;
    }

    private void openModal(Modal m) {
        modal = m;
        if (m == Modal.LIBRARY) {
            loadLibrary();
        }
        rebuild();
    }

    private void closeModal() {
        modal = Modal.NONE;
        rebinding = null;
        pendingDoc = null;
        saveIfDirty();
        rebuild();
    }

    private void addDoc(SkinDoc doc) {
        if (capes) {
            doc.shape = fileView() ? PlayerGeometry.SHEET : elytra ? PlayerGeometry.ELYTRA : PlayerGeometry.CAPE;
        }
        if (docs.isEmpty()) {
            docs.add(doc);
            active = 0;
        } else if (!cfg.allowMultiSkin) {
            docs.set(Math.max(0, Math.min(active, docs.size() - 1)), doc);
        } else if (docs.size() < 3) {
            docs.add(doc);
            active = docs.size() - 1;
        } else {
            pendingDoc = doc;
            modal = Modal.REPLACE;
            undo.clear();
            redo.clear();
            clearSelection();
            rebuild();
            return;
        }
        undo.clear();
        redo.clear();
        clearSelection();
        dirty = true;
    }

    private void pickSkin(Consumer<Integer> action) {
        if (docs.size() <= 1) {
            action.accept(0);
        } else {
            pickAction = action;
            openModal(Modal.PICK_SKIN);
        }
    }

    private static boolean looksSlim(SkinDoc doc) {
        return (doc.pixels[20 * 64 + 47] >>> 24) == 0 && (doc.pixels[52 * 64 + 39] >>> 24) == 0;
    }

    private void openFromComputer() {
        if (busy) {
            return;
        }
        busy = true;
        if (modal != Modal.NONE) {
            closeModal();
        }
        Thread thread = new Thread(() -> {
            String chosen = null;
            String failure = null;
            try {
                chosen = caldoris.hearth.util.FilePicker.open("Open a skin (PNG)");
            } catch (Throwable t) {
                failure = "Couldn't open the file window here - drag the skin file onto the game instead.";
            }
            String path = chosen;
            String problem = failure;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                if (problem != null) {
                    say(problem, RED);
                } else if (path != null && !Compat.isBlank(path)) {
                    openSkinFile(Compat.path(path));
                }
                rebuild();
            });
        }, "hearth-editor-open");
        thread.setDaemon(true);
        thread.start();
    }

    private void openSkinFile(Path file) {
        if (capes) {
            try {
                byte[] png = caldoris.hearth.cape.Capes.normalize(Files.readAllBytes(file), false);
                if (png == null) {
                    say("That isn't a cape picture.", RED);
                } else {
                    addCape(png, file.getFileName().toString().replaceAll("(?i)\\.png$", ""));
                }
            } catch (IOException | RuntimeException e) {
                say("Couldn't open that cape: " + e.getMessage(), RED);
            }
            return;
        }
        try {
            SkinUploader.ValidSkin valid = SkinUploader.validate(file);
            String name = file.getFileName().toString().replaceAll("(?i)\\.png$", "");
            SkinDoc doc = SkinDoc.fromPng(valid.bytes(), name, false);
            doc.slim = looksSlim(doc);
            addDoc(doc);
            say("Opened " + name + ".", GREEN);
        } catch (SkinUploader.SkinProblemException | IOException | RuntimeException e) {
            say("Couldn't open that skin: " + e.getMessage(), RED);
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (paths.isEmpty() || busy || (modal != Modal.NONE && modal != Modal.FILE && modal != Modal.LIBRARY)) {
            return;
        }
        if (modal != Modal.NONE) {
            closeModal();
        }
        int opened = 0;
        for (Path path : paths) {
            if (opened >= 3 || modal == Modal.REPLACE) {
                break;
            }
            openSkinFile(path);
            opened++;
        }
        rebuild();
    }

    private void loadLibrary() {
        libraryLoading = true;
        librarySkins = null;
        libraryPage = 0;
        Thread thread = new Thread(() -> {
            List<SkinLibrary.LibrarySkin> list = null;
            try {
                list = SkinLibrary.list();
            } catch (Exception ignored) {
            }
            List<SkinLibrary.LibrarySkin> finalList = list == null ? new ArrayList<>() : list;
            Minecraft.getInstance().execute(() -> {
                librarySkins = finalList;
                libraryLoading = false;
                if (modal == Modal.LIBRARY) {
                    rebuild();
                }
            });
        }, "hearth-editor-library");
        thread.setDaemon(true);
        thread.start();
    }

    private void saveToComputer(SkinDoc d) {
        if (busy) {
            return;
        }
        busy = true;
        closeModal();
        Thread thread = new Thread(() -> {
            String chosen = null;
            String failure = null;
            try {
                chosen = caldoris.hearth.util.FilePicker.save("Save skin", d.name.replaceAll("[\\\\/:*?\"<>|]", "_") + ".png");
            } catch (Throwable t) {
                failure = "Couldn't open the file window here.";
            }
            String path = chosen;
            String problem = failure;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                try {
                    if (problem != null) {
                        say(problem, RED);
                    } else if (path != null && !Compat.isBlank(path)) {
                        Path target = Compat.path(path.toLowerCase().endsWith(".png") ? path : path + ".png");
                        Files.write(target, capes ? d.capePng() : d.toPng());
                        say("Saved to " + target.getFileName(), GREEN);
                    }
                } catch (IOException | RuntimeException e) {
                    say("Couldn't save: " + e.getMessage(), RED);
                }
                rebuild();
            });
        }, "hearth-editor-save");
        thread.setDaemon(true);
        thread.start();
    }

    private void saveToLibrary(SkinDoc d, String name) {
        String clean = SkinLibrary.cleanName(name, capes ? "My cape" : "Edited Skin");
        busy = true;
        modal = Modal.NONE;
        rebuild();
        if (capes) {
            busy = false;
            d.name = Compat.isBlank(name) ? "My cape" : name.trim();
            say("Saving...", YELLOW);
            cape(() -> {
                caldoris.hearth.cape.CapeShelf.save(d.name, d.capePng());
                return "Saved \"" + d.name + "\" to your library.";
            });
            return;
        }
        Thread thread = new Thread(() -> {
            String result;
            int color = GREEN;
            try {
                SkinLibrary.add(clean, d.slim ? SkinUploader.Model.SLIM : SkinUploader.Model.CLASSIC, d.toPngOpaqueBase(), null);
                result = "Saved \"" + clean + "\" to your library.";
            } catch (Exception e) {
                result = "Couldn't save to the library: " + e.getMessage();
                color = RED;
            }
            String finalResult = result;
            int finalColor = color;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                say(finalResult, finalColor);
            });
        }, "hearth-editor-library-save");
        thread.setDaemon(true);
        thread.start();
    }

    private void applyToAccount(SkinDoc d) {
        if (busy) {
            return;
        }
        busy = true;
        closeModal();
        say("Uploading your skin to Mojang...", YELLOW);
        Thread thread = new Thread(() -> {
            String result;
            int color = GREEN;
            Path temp = null;
            try {
                temp = Files.createTempFile("hearth-skin", ".png");
                Files.write(temp, d.toPngOpaqueBase());
                SkinUploader.ValidSkin valid = SkinUploader.validate(temp);
                SkinUploader.UploadOutcome outcome = SkinUploader.upload(valid, d.slim ? SkinUploader.Model.SLIM : SkinUploader.Model.CLASSIC);
                result = outcome.confirmed()
                        ? "Applied! Rejoin a server to see it (singleplayer needs a full game restart)."
                        : "Sent to Mojang - it can take a minute to show up.";
            } catch (SkinUploader.SkinProblemException | SkinUploader.UploadException e) {
                result = e.getMessage();
                color = RED;
            } catch (Exception e) {
                result = "Couldn't apply it: " + e.getMessage();
                color = RED;
            } finally {
                if (temp != null) {
                    try {
                        Files.deleteIfExists(temp);
                    } catch (IOException ignored) {
                    }
                }
            }
            String finalResult = result;
            int finalColor = color;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                say(finalResult, finalColor);
            });
        }, "hearth-editor-apply");
        thread.setDaemon(true);
        thread.start();
    }

    private void buildModal() {
        int boxW = 230;
        String title;
        int rows;
        switch (modal) {
            case FILE: {
                title = "File";
                rows = capes ? 8 : 7;
            } break;
            case CONTROLS: {
                title = "Controls";
                rows = EditorSettings.ACTIONS.length + 3;
            } break;
            case SETTINGS: {
                title = "Settings";
                rows = 7;
            } break;
            case SEND: {
                title = "Send to...";
                rows = SEND_ROWS + 3;
            } break;
            case LIBRARY: {
                title = "Open from your library";
                rows = 8;
            } break;
            case SAVE_LIBRARY: {
                title = "Save to your library";
                rows = 3;
            } break;
            case REPLACE: {
                title = "Three " + noun() + "s are open - get rid of which one?";
                rows = 5;
            } break;
            case PICK_SKIN: {
                title = "Which " + noun() + "?";
                rows = 5;
            } break;
            default: {
                title = "";
                rows = 0;
            } break;
        }
        int boxH = 34 + rows * 22 + 8;
        int bx = (this.width - boxW) / 2;
        int by = Math.max(4, (this.height - boxH) / 2);
        if (modal != Modal.SKIN_MENU) {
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
        }
        int y = by + 24;
        int w = boxW - 20;
        int x = bx + 10;
        switch (modal) {
            case FILE: {
                if (capes) {
                    buildCapeFileMenu(x, y, w);
                    break;
                }
                modalButton(x, y, w, "Open from Computer...", this::openFromComputer);
                modalButton(x, y + 22, w, "Open from Library...", () -> openModal(Modal.LIBRARY));
                modalButton(x, y + 44, w, "Save to Computer...", () -> pickSkin(index -> saveToComputer(docs.get(index))));
                modalButton(x, y + 66, w, "Save to Library...", () -> pickSkin(index -> {
                    saveIndex = index;
                    modal = Modal.SAVE_LIBRARY;
                    rebuild();
                }));
                modalButton(x, y + 88, w, "Apply to My Account", () -> pickSkin(index -> applyToAccount(docs.get(index))));
                modalButton(x, y + 110, w, "New Blank Skin", () -> {
                    modal = Modal.NONE;
                    addDoc(SkinDoc.blank("New Skin", false));
                    if (modal == Modal.NONE) {
                        rebuild();
                    }
                });
                modalButton(x, y + 132, w, "Close", this::closeModal);
            } break;
            case PICK_SKIN: {
                for (int i = 0; i < docs.size(); i++) {
                    int index = i;
                    modalButton(x, y, w, String.valueOf(i + 1), () -> {
                        Consumer<Integer> action = pickAction;
                        pickAction = null;
                        modal = Modal.NONE;
                        rebuild();
                        if (action != null) {
                            action.accept(index);
                        }
                    });
                    y += 22;
                }
                modalButton(x, y + 6, w, "Cancel", this::closeModal);
            } break;
            case REPLACE: {
                for (int i = 0; i < docs.size(); i++) {
                    int index = i;
                    modalButton(x, y, w, "Replace " + noun() + " " + (i + 1), () -> {
                        if (pendingDoc != null) {
                            docs.set(index, pendingDoc);
                            active = index;
                            pendingDoc = null;
                            dirty = true;
                        }
                        closeModal();
                    });
                    y += 22;
                }
                modalButton(x, y + 6, w, "Cancel", this::closeModal);
            } break;
            case SKIN_MENU: {
                addRenderableOnly((Renderable) (g, mouseX, mouseY, pt) -> {
                    for (GuiEventListener widget : modalWidgets) {
                        if (widget instanceof Button) {
                            caldoris.hearth.client.HomeStyle.round(g, ((Button) widget).getX(), ((Button) widget).getY(),
                                    ((Button) widget).getWidth(), ((Button) widget).getHeight(), 3, caldoris.hearth.client.HomeStyle.PANEL);
                            caldoris.hearth.client.HomeStyle.button(g, this.font, (Button) widget, mouseX, mouseY);
                        }
                    }
                });
                int menuW = 92;
                int mx = Math.max(2, Math.min(this.width - menuW - 2, menuX));
                int my = Math.max(2, Math.min(this.height - 46, menuY - 40));
                modalButton(mx, my, menuW, ROW + 2, "Select " + noun() + " " + (menuDoc + 1), () -> {
                    active = menuDoc;
                    closeModal();
                });
                modalButton(mx, my + ROW + 4, menuW, ROW + 2, "Remove " + noun() + " " + (menuDoc + 1), () -> {
                    int index = menuDoc;
                    closeModal();
                    removeDoc(index);
                }).active = docs.size() > 1;
            } break;
            case CONTROLS: {
                for (String[] action : EditorSettings.ACTIONS) {
                    String id = action[0];
                    boolean waiting = id.equals(rebinding);
                    modalButton(x, y, w, action[1] + ": " + (waiting ? "press a key..." : EditorSettings.keyName(cfg.keys.get(id))), () -> {
                        rebinding = id;
                        rebuild();
                    });
                    y += 22;
                }
                modalButton(x, y, w, "Shift + left drag rotates: " + (cfg.shiftLeftRotates ? "On" : "Off"), () -> {
                    cfg.shiftLeftRotates = !cfg.shiftLeftRotates;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 22, w, "Right drag moves the player: " + (cfg.rightDragPans ? "On" : "Off"), () -> {
                    cfg.rightDragPans = !cfg.rightDragPans;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 44, w, "Done", this::closeModal);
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
                    modalButton(x, y + 24 + i * 22, w, target.label(), () -> sendSkin(target));
                }
                if (targets.isEmpty()) {
                    modalButton(x, y + 24, w, sendSearch.isEmpty() ? "No friends or chats yet" : "No matches", this::closeModal).active = false;
                }
                String cancel = targets.size() > SEND_ROWS ? "Cancel (scroll for more)" : "Cancel";
                modalButton(x, y + 24 + SEND_ROWS * 22, w, cancel, this::closeModal);
            } break;
            case SETTINGS: {
                skinViewButton = modalButton(x, y, w, (capes ? "Cape view: " : "Skin view: ") + (fileView() ? (capes ? "Cape file" : "Skin file") : "3D model"), () -> {
                    setFileView(!fileView());
                    settingsDirty = true;
                    clearSelection();
                    fileZoomOverride = 0;
                    filePanX = 0;
                    filePanY = 0;
                    dirty = true;
                    rebuild();
                });
                modalButton(x, y + 22, w, "Pixel grid: " + (cfg.showGrid ? "On" : "Off"), () -> {
                    cfg.showGrid = !cfg.showGrid;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 44, w, "Picker returns to last tool: " + (cfg.pickerSwitchesBack ? "On" : "Off"), () -> {
                    cfg.pickerSwitchesBack = !cfg.pickerSwitchesBack;
                    settingsDirty = true;
                    rebuild();
                });
                modalButton(x, y + 66, w, "Invert scroll zoom: " + (cfg.invertZoom ? "On" : "Off"), () -> {
                    cfg.invertZoom = !cfg.invertZoom;
                    settingsDirty = true;
                    rebuild();
                });
                String hover = cfg.hoverStyle == 1 ? "Outline" : cfg.hoverStyle == 2 ? "Nothing" : "Highlight";
                modalButton(x, y + 88, w, "Hovered pixel: " + hover, () -> {
                    cfg.hoverStyle = (cfg.hoverStyle + 1) % 3;
                    settingsDirty = true;
                    dirty = true;
                    rebuild();
                });
                modalButton(x, y + 110, w, "Selection: " + (cfg.outlineSelection ? "Outline" : "Highlight"), () -> {
                    cfg.outlineSelection = !cfg.outlineSelection;
                    settingsDirty = true;
                    dirty = true;
                    rebuild();
                });
                modalButton(x, y + 132, w, "Done", this::closeModal);
            } break;
            case LIBRARY: {
                if (libraryLoading || librarySkins == null) {
                    modalButton(x, y, w, "Loading your library...", () -> {
                    }).active = false;
                } else if (librarySkins.isEmpty()) {
                    modalButton(x, y, w, "Your library is empty", () -> {
                    }).active = false;
                } else {
                    int perPage = 5;
                    int start = libraryPage * perPage;
                    for (int i = start; i < Math.min(librarySkins.size(), start + perPage); i++) {
                        SkinLibrary.LibrarySkin skin = librarySkins.get(i);
                        modalButton(x, y, w, skin.name(), () -> {
                            try {
                                SkinDoc doc = SkinDoc.fromPng(skin.png(), skin.name(), skin.model() == SkinUploader.Model.SLIM);
                                doc.libraryId = skin.id();
                                modal = Modal.NONE;
                                addDoc(doc);
                                if (modal == Modal.NONE) {
                                    rebuild();
                                }
                            } catch (IOException e) {
                                say("Couldn't open it: " + e.getMessage(), RED);
                                closeModal();
                            }
                        });
                        y += 22;
                    }
                    int pages = (librarySkins.size() + perPage - 1) / perPage;
                    modalButton(x, by + boxH - 52, 60, "Prev", () -> {
                        libraryPage--;
                        rebuild();
                    }).active = libraryPage > 0;
                    modalButton(x + w - 60, by + boxH - 52, 60, "Next", () -> {
                        libraryPage++;
                        rebuild();
                    }).active = libraryPage < pages - 1;
                }
                modalButton(x, by + boxH - 28, w, "Close", this::closeModal);
            } break;
            case SAVE_LIBRARY: {
                SkinDoc target = docs.get(Math.max(0, Math.min(saveIndex, docs.size() - 1)));
                nameBox = new EditBox(this.font, x, y, w, 20, Component.literal("Name"));
                nameBox.setMaxLength(SkinLibrary.MAX_NAME_LENGTH);
                nameBox.setValue(target.name);
                addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
                modalWidgets.add(addOurWidget(nameBox));
                this.setFocused(nameBox);
                modalButton(x, y + 26, w / 2 - 2, "Save", () -> saveToLibrary(target, nameBox == null ? "Edited Skin" : nameBox.getValue()));
                modalButton(x + w / 2 + 2, y + 26, w / 2 - 2, "Cancel", this::closeModal);
            } break;
            default: {
            } break;
        }
    }

    private void buildCapeFileMenu(int x, int y, int w) {
        modalButton(x, y, w, "Open from Computer...", this::openFromComputer);
        modalButton(x, y + 22, w, "Open from Library...", () -> openShelf(false));
        modalButton(x, y + 44, w, "Open from Preset Capes...", () -> openShelf(true));
        modalButton(x, y + 66, w, "Save to Computer...", () -> pickSkin(index -> saveToComputer(docs.get(index))));
        modalButton(x, y + 88, w, "Save to Library...", () -> pickSkin(index -> {
            saveIndex = index;
            modal = Modal.SAVE_LIBRARY;
            rebuild();
        }));
        modalButton(x, y + 110, w, "Apply to My Account", () -> pickSkin(index -> applyCape(docs.get(index))));
        modalButton(x, y + 132, w, "New Blank Cape", () -> {
            modal = Modal.NONE;
            addDoc(SkinDoc.blankCape("New Cape"));
            if (modal == Modal.NONE) {
                rebuild();
            }
        });
        modalButton(x, y + 154, w, "Close", this::closeModal);
    }

    private void openShelf(boolean presets) {
        closeModal();
        Minecraft.getInstance().setScreenAndShow(new CapeShelfScreen(this, presets, this::addCape));
    }

    private void applyCape(SkinDoc d) {
        closeModal();
        say("Putting your cape on...", YELLOW);
        cape(() -> {
            caldoris.hearth.cape.Capes.publish(caldoris.hearth.identity.PlayerIdentity.localUuid(), d.capePng());
            return "You're wearing it! Everyone with Hearth can see it.";
        });
    }

    private interface CapeTask {
        String run() throws Exception;
    }

    private void cape(CapeTask task) {
        Thread thread = new Thread(() -> {
            String result;
            int color = GREEN;
            try {
                result = task.run();
            } catch (Exception e) {
                result = "That didn't work: " + e.getMessage();
                color = RED;
            }
            String said = result;
            int saidColor = color;
            Minecraft.getInstance().execute(() -> say(said, saidColor));
        }, "hearth-cape-task");
        thread.setDaemon(true);
        thread.start();
    }

    private Button modalButton(int x, int y, int w, String label, Runnable action) {
        return modalButton(x, y, w, 20, label, action);
    }

    private Button modalButton(int x, int y, int w, int h, String label, Runnable action) {
        Button b = Button.builder(Component.literal(label), pressed -> action.run()).bounds(x, y, w, h).build();
        this.addWidget(b);
        modalWidgets.add(b);
        return b;
    }

    private void drawColorPicker(GuiGraphicsExtractor g) {
        drawWheel(g, false);
    }

    private void drawWheel(GuiGraphicsExtractor g, boolean big) {
        int cx = wheelCx(big);
        int cy = wheelCy(big);
        int out = wheelOut(big);
        int in = wheelIn(big);
        int square = wheelSquare(big);
        if (drawWheelPicture(g, big, cx, cy, out, in, square)) {
            double picAngle = hue * 2 * Math.PI;
            marker(g, cx + (int) Math.round(Math.cos(picAngle) * (in + out) / 2.0),
                    cy + (int) Math.round(Math.sin(picAngle) * (in + out) / 2.0));
            marker(g, cx - square / 2 + Math.round(sat * (square - 1)), cy - square / 2 + Math.round((1 - val) * (square - 1)));
            return;
        }
        for (int dy = -out; dy <= out; dy++) {
            for (int dx = -out; dx <= out; dx++) {
                double r = Math.hypot(dx, dy);
                if (r >= in && r <= out) {
                    float h = (float) ((Math.atan2(dy, dx) / (2 * Math.PI) + 1.0) % 1.0);
                    g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, 0xFF000000 | (Color.HSBtoRGB(h, 1, 1) & 0xFFFFFF));
                }
            }
        }
        double angle = hue * 2 * Math.PI;
        marker(g, cx + (int) Math.round(Math.cos(angle) * (in + out) / 2.0),
                cy + (int) Math.round(Math.sin(angle) * (in + out) / 2.0));
        int sx0 = cx - square / 2;
        int sy0 = cy - square / 2;
        for (int y = 0; y < square; y++) {
            for (int x = 0; x < square; x++) {
                g.fill(sx0 + x, sy0 + y, sx0 + x + 1, sy0 + y + 1,
                        0xFF000000 | (Color.HSBtoRGB(hue, x / (float) (square - 1), 1 - y / (float) (square - 1)) & 0xFFFFFF));
            }
        }
        marker(g, sx0 + Math.round(sat * (square - 1)), sy0 + Math.round((1 - val) * (square - 1)));
    }

    private void marker(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFFFFFFFF);
        g.fill(x - 1, y - 1, x + 2, y + 2, cfg.currentColor);
    }

    private boolean wheelPress(double mx, double my, boolean big) {
        double dist = Math.hypot(mx - wheelCx(big), my - wheelCy(big));
        if (dist >= wheelIn(big) - 1 && dist <= wheelOut(big) + 2) {
            drag = Drag.HUE;
        } else if (Math.abs(mx - wheelCx(big)) <= wheelSquare(big) / 2.0 + 1 && Math.abs(my - wheelCy(big)) <= wheelSquare(big) / 2.0 + 1) {
            drag = Drag.SV;
        } else {
            return false;
        }
        wheelBig = big;
        pickerPointer(mx, my);
        return true;
    }

    private void pickerPointer(double mx, double my) {
        int cx = wheelCx(wheelBig);
        int cy = wheelCy(wheelBig);
        int square = wheelSquare(wheelBig);
        if (drag == Drag.HUE) {
            float h = (float) ((Math.atan2(my - cy, mx - cx) / (2 * Math.PI) + 1.0) % 1.0);
            setHsv(h, sat, val);
        } else if (drag == Drag.SV) {
            float s = (float) ((mx - (cx - square / 2.0)) / (square - 1));
            float v = 1 - (float) ((my - (cy - square / 2.0)) / (square - 1));
            setHsv(hue, s, v);
        }
    }

    private boolean hasSelection() {
        return !sel.isEmpty();
    }

    private int fileZoom() {
        if (fileZoomOverride > 0) {
            return fileZoomOverride;
        }
        int n = Math.max(1, docs.size());
        int cellW = (vpW - 16 - (n - 1) * FILE_GAP) / n;
        int cellH = vpH - 30;
        if (capes) {
            return Math.max(1, Math.min(cellW / 64, cellH / 32) * 3 / 4);
        }
        return Math.max(1, Math.min(cellW, cellH) / 64);
    }

    private int fileLeft(int doc) {
        int z = fileZoom();
        int n = Math.max(1, docs.size());
        int total = n * 64 * z + (n - 1) * FILE_GAP;
        return vpX + (vpW - total) / 2 + doc * (64 * z + FILE_GAP) + filePanX;
    }

    private int fileTop() {
        return vpY + (vpH - sheetRows() * fileZoom()) / 2 - 6 + filePanY;
    }

    private int fileDocAt(double mx, double my) {
        if (mx < vpX || mx >= vpX + vpW || my < vpY || my >= vpY + vpH) {
            return -1;
        }
        int z = fileZoom();
        for (int i = 0; i < docs.size(); i++) {
            if (mx >= fileLeft(i) && mx < fileLeft(i) + 64 * z && my >= fileTop() && my < fileTop() + sheetRows() * z) {
                return i;
            }
        }
        return -1;
    }

    private int fileTexelX(int doc, double mx) {
        return (int) Math.floor((mx - fileLeft(doc)) / fileZoom());
    }

    private int fileTexelY(double my) {
        return (int) Math.floor((my - fileTop()) / fileZoom());
    }

    private static int clamp63(int v) {
        return Math.max(0, Math.min(63, v));
    }

    private int[] fileCompose(SkinDoc d) {
        int[] out = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                if (y >= sheetRows()) {
                    continue;
                }
                int argb = d.pixels[y * 64 + x];
                int a = argb >>> 24;
                int base = (((x >> 1) + (y >> 1)) & 1) == 0 ? 0x44 : 0x33;
                int r = ((argb >> 16) & 255) * a / 255 + base * (255 - a) / 255;
                int gr = ((argb >> 8) & 255) * a / 255 + base * (255 - a) / 255;
                int b = (argb & 255) * a / 255 + base * (255 - a) / 255;
                out[y * 64 + x] = 0xFF000000 | (r << 16) | (gr << 8) | b;
            }
        }
        return out;
    }

    private void fileRefreshTextures() {
        for (int i = 0; i < docs.size() && i < fileTex.length; i++) {
            int[] composed = fileCompose(docs.get(i));
            int stamp = java.util.Arrays.hashCode(composed);
            if (fileTex[i] != null && fileTexStamp[i] == stamp) {
                continue;
            }
            GuiImages.Tex made = GuiImages.registerRaw(composed, 64, 64);
            if (made != null) {
                GuiImages.release(fileTex[i]);
                fileTex[i] = made;
                fileTexStamp[i] = stamp;
            }
        }
    }

    private void drawFileView(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        fileRefreshTextures();
        int z = fileZoom();
        int top = fileTop();
        skinLabels.clear();
        for (int i = 0; i < docs.size() && i < fileTex.length; i++) {
            int left = fileLeft(i);
            if (!GuiImages.draw(g, fileTex[i], left, top, 64 * z, 64 * z)) {
                center(g, "Can't show the skin file here", vpY + vpH / 2, GRAY);
                return;
            }
            if (cfg.showGrid && z >= 3) {
                for (int k = 0; k <= 64; k++) {
                    g.fill(left + k * z, top, left + k * z + 1, top + sheetRows() * z, 0x60808080);
                }
                for (int k = 0; k <= sheetRows(); k++) {
                    for (int c = 0; c < 64; c++) {
                        g.fill(left + c * z + 1, top + k * z, left + (c + 1) * z, top + k * z + 1, 0x60808080);
                    }
                }
            }
            for (Box box : docs.get(i).boxes()) {
                for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                    int[] r = box.rect(face);
                    outline(g, left + r[0] * z, top + r[1] * z, r[2] * z, r[3] * z, capes ? 0x66FFFFFF : 0x22FFFFFF);
                }
            }
            outline(g, left - 1, top - 1, 64 * z + 2, sheetRows() * z + 2, i == active ? YELLOW : 0x66FFFFFF);
            String label = String.valueOf(i + 1);
            int lw = this.font.width(label);
            int lx = left + 32 * z;
            boolean over = mouseX >= lx - 10 && mouseX < lx + 10 && mouseY >= top + sheetRows() * z + 3 && mouseY < top + sheetRows() * z + 15;
            g.text(this.font, label, lx - lw / 2, top + sheetRows() * z + 5, i == active ? YELLOW : (over ? WHITE : GRAY), true);
            skinLabels.add(new Area(i, lx - 10, top + sheetRows() * z + 3, 20, 12));
        }
        int overDoc = modal == Modal.NONE && drag == Drag.NONE && !pasteMode ? fileDocAt(mouseX, mouseY) : -1;
        if (overDoc >= 0 && cfg.hoverStyle != 2) {
            int hx = fileLeft(overDoc) + fileTexelX(overDoc, mouseX) * z;
            int hy = top + fileTexelY(mouseY) * z;
            if (cfg.hoverStyle == 1) {
                outline(g, hx, hy, z, z, 0xFFFFFFFF);
            } else {
                g.fill(hx, hy, hx + z, hy + z, 0x30FFFFFF);
            }
        }
        if (drag != Drag.FILE_MOVE) {
            drawSelected(g, -1, 0, 0, 0xFFFFFFFF, false);
        }
        if (drag == Drag.FILE_MOVE && fileDropDoc >= 0) {
            drawSelected(g, fileDropDoc == fileGrabDoc ? -1 : fileDropDoc, fileDropX, fileDropY, 0xFF66CCFF, true);
        }
    }

    private void drawSelected(GuiGraphicsExtractor g, int onto, int dx, int dy, int color, boolean picture) {
        int z = fileZoom();
        for (int bit = sel.nextSetBit(0); bit >= 0; bit = sel.nextSetBit(bit + 1)) {
            int doc = bit / 4096;
            if (doc >= docs.size()) {
                break;
            }
            int x = bit % 64 + dx;
            int y = (bit % 4096) / 64 + dy;
            if (x < 0 || x > 63 || y < 0 || y > 63) {
                continue;
            }
            int left = fileLeft(onto < 0 ? doc : onto) + x * z;
            int top = fileTop() + y * z;
            int argb = docs.get(doc).pixels[bit % 4096];
            if (picture && (argb >>> 24) > 0) {
                g.fill(left, top, left + z, top + z, (argb & 0xFFFFFF) | 0xB0000000);
            }
            int out = outlineOnly && !picture ? 1 : 0;
            if (out == 0) {
                g.fill(left, top, left + z, top + z, (color & 0xFFFFFF) | 0x28000000);
            }
            if (bit % 64 == 0 || !sel.get(bit - 1)) {
                g.fill(left - out, top, left - out + 1, top + z, color);
            }
            if (bit % 64 == 63 || !sel.get(bit + 1)) {
                g.fill(left + z - 1 + out, top, left + z + out, top + z, color);
            }
            if (bit % 4096 < 64 || !sel.get(bit - 64)) {
                g.fill(left, top - out, left + z, top - out + 1, color);
            }
            if (bit % 4096 >= 4032 || !sel.get(bit + 64)) {
                g.fill(left, top + z - 1 + out, left + z, top + z + out, color);
            }
        }
    }

    private void drawFileRect(GuiGraphicsExtractor g, int doc, int x0, int y0, int x1, int y1, int color) {
        int z = fileZoom();
        int left = fileLeft(doc) + x0 * z;
        int topY = fileTop() + y0 * z;
        int w = (x1 - x0 + 1) * z;
        int h = (y1 - y0 + 1) * z;
        g.fill(left, topY, left + w, topY + h, (color & 0xFFFFFF) | 0x28000000);
        outline(g, left - 1, topY - 1, w + 2, h + 2, 0xFF000000);
        outline(g, left, topY, w, h, color);
    }

    private int[] fileFaceAt(int doc, int tx, int ty) {
        for (Box box : docs.get(doc).boxes()) {
            for (PlayerGeometry.Face face : PlayerGeometry.Face.values()) {
                int[] r = box.rect(face);
                if (tx >= r[0] && tx < r[0] + r[2] && ty >= r[1] && ty < r[1] + r[3]) {
                    return r;
                }
            }
        }
        return null;
    }

    private void fileApplyTool(int doc, int tx, int ty) {
        if (tx < 0 || tx > 63 || ty < 0 || ty > 63 || doc < 0 || doc >= docs.size()) {
            return;
        }
        active = doc;
        int pixel = ty * 64 + tx;
        switch (tool) {
            case PENCIL: setPixel(doc, pixel, cfg.currentColor); break;
            case ERASER: setPixel(doc, pixel, 0); break;
            case FILL: {
                int[] face = fileFaceAt(doc, tx, ty);
                if (face != null) {
                    fillRegion(doc, pixel, face);
                }
            } break;
            case PICKER: {
                int argb = docs.get(doc).pixels[pixel];
                if ((argb >>> 24) > 0) {
                    setColor(argb);
                    if (cfg.pickerSwitchesBack) {
                        tool = toolBeforePicker;
                    }
                    rebuild();
                }
            } break;
            default: {
            } break;
        }
    }

    private void fileStrokeTo(int doc, int tx, int ty) {
        if (fileLastX < 0) {
            fileApplyTool(doc, tx, ty);
        } else {
            int dx = Math.abs(tx - fileLastX);
            int dy = Math.abs(ty - fileLastY);
            int steps = Math.max(dx, dy);
            for (int i = 1; i <= Math.max(1, steps); i++) {
                fileApplyTool(doc, fileLastX + Math.round((tx - fileLastX) * (float) i / Math.max(1, steps)),
                        fileLastY + Math.round((ty - fileLastY) * (float) i / Math.max(1, steps)));
            }
        }
        fileLastX = tx;
        fileLastY = ty;
    }

    private boolean fileMousePressed(MouseButtonEvent event) {
        if (event.button() == 1) {
            if (cfg.rightDragPans) {
                drag = Drag.FILE_PAN;
            }
            return true;
        }
        if (event.button() != 0) {
            return false;
        }
        boolean ctrl = selectLock || (event.modifiers() & (2 | 8)) != 0;
        int doc = fileDocAt(event.x(), event.y());
        if (doc < 0) {
            if (tool == Tool.SELECT && !sel.isEmpty() && !ctrl) {
                clearSelection();
                rebuild();
            }
            drag = Drag.FILE_PAN;
            return true;
        }
        int tx = fileTexelX(doc, event.x());
        int ty = fileTexelY(event.y());
        if (pasteMode) {
            filePasteAt(doc, tx, ty);
            pasteMode = (event.modifiers() & 1) != 0;
            rebuild();
            return true;
        }
        if (tool == Tool.SELECT) {
            if (!ctrl && sel.get(doc * 4096 + ty * 64 + tx)) {
                drag = Drag.FILE_MOVE;
                fileGrabDoc = doc;
                fileGrabX = tx;
                fileGrabY = ty;
                fileDropDoc = doc;
                fileDropX = 0;
                fileDropY = 0;
                return true;
            }
            active = doc;
            if (!ctrl) {
                clearSelection();
            }
            selRemoving = ctrl && sel.get(doc * 4096 + ty * 64 + tx);
            selBase = (BitSet) sel.clone();
            fileSelStart = new int[]{doc, tx, ty};
            selectArea(doc, tx, ty, tx, ty);
            drag = Drag.FILE_SELECT;
            rebuild();
            return true;
        }
        beginStroke();
        fileLastX = -1;
        fileLastY = -1;
        if (tool == Tool.PENCIL || tool == Tool.ERASER) {
            fileStrokeTo(doc, tx, ty);
            drag = Drag.FILE_PAINT;
        } else {
            fileApplyTool(doc, tx, ty);
            drag = Drag.NONE;
            endStroke();
        }
        return true;
    }

    private void fileMouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag == Drag.FILE_PAN) {
            filePanX += (int) Math.round(dx);
            filePanY += (int) Math.round(dy);
        } else if (drag == Drag.FILE_PAINT) {
            int doc = active < docs.size() ? active : 0;
            fileStrokeTo(doc, fileTexelX(doc, event.x()), fileTexelY(event.y()));
        } else if (drag == Drag.FILE_SELECT && fileSelStart != null) {
            int doc = fileSelStart[0];
            int tx = clamp63(fileTexelX(doc, event.x()));
            int ty = clamp63(fileTexelY(event.y()));
            selectArea(doc, Math.min(fileSelStart[1], tx), Math.min(fileSelStart[2], ty), Math.max(fileSelStart[1], tx), Math.max(fileSelStart[2], ty));
        } else if (drag == Drag.FILE_MOVE) {
            fileDropDoc = fileDocAt(event.x(), event.y());
            if (fileDropDoc >= 0) {
                fileDropX = fileTexelX(fileDropDoc, event.x()) - fileGrabX;
                fileDropY = fileTexelY(event.y()) - fileGrabY;
            }
        }
    }

    private void fileMouseReleased(MouseButtonEvent event) {
        if (drag == Drag.FILE_PAINT) {
            endStroke();
            fileLastX = -1;
        } else if (drag == Drag.FILE_SELECT) {
            rebuild();
        } else if (drag == Drag.FILE_MOVE) {
            boolean shift = (event.modifiers() & 1) != 0;
            if (fileDropDoc >= 0 && (fileDropDoc != fileGrabDoc || fileDropX != 0 || fileDropY != 0)) {
                fileMoveSelection(fileDropDoc, fileDropX, fileDropY, shift || fileDropDoc != fileGrabDoc);
            }
            fileDropDoc = -1;
            rebuild();
        }
    }

    private void fileMoveSelection(int toDoc, int dx, int dy, boolean copyOnly) {
        boolean otherSkin = toDoc != fileGrabDoc;
        BitSet moved = new BitSet();
        List<int[]> writes = new ArrayList<>();
        for (int bit = sel.nextSetBit(0); bit >= 0; bit = sel.nextSetBit(bit + 1)) {
            int doc = bit / 4096;
            int x = bit % 64 + dx;
            int y = (bit % 4096) / 64 + dy;
            if (doc >= docs.size() || x < 0 || x > 63 || y < 0 || y > 63) {
                continue;
            }
            int target = otherSkin ? toDoc : doc;
            moved.set(target * 4096 + y * 64 + x);
            int argb = docs.get(doc).pixels[bit % 4096];
            if ((argb >>> 24) > 0 || cfg.pasteClears) {
                writes.add(new int[]{target, y * 64 + x, argb});
            }
        }
        beginStroke();
        if (!copyOnly) {
            for (int bit = sel.nextSetBit(0); bit >= 0; bit = sel.nextSetBit(bit + 1)) {
                if (bit / 4096 < docs.size()) {
                    setPixel(bit / 4096, bit % 4096, 0);
                }
            }
        }
        for (int[] write : writes) {
            setPixel(write[0], write[1], write[2]);
        }
        endStroke();
        sel.clear();
        sel.or(moved);
        active = toDoc;
        say(copyOnly ? "Copied." : "Moved.", GREEN);
    }

    private void filePasteAt(int doc, int tx, int ty) {
        Map<Integer, Integer> writes = pasteWrites(doc, tx, ty, null);
        if (writes.isEmpty()) {
            return;
        }
        paste(doc, writes);
        sel.clear();
        for (int pixel : writes.keySet()) {
            sel.set(doc * 4096 + pixel);
        }
    }

    private void refreshImage() {
        if (docs.isEmpty()) {
            return;
        }
        int pxW = GuiImages.pixels(vpW);
        int pxH = GuiImages.pixels(vpH);
        double shrink = Math.min(1.0, (cfg.showGrid ? 2600.0 : 1100.0) / Math.max(pxW, pxH));
        int w = Math.max(40, (int) (pxW * shrink));
        int h = Math.max(40, (int) (pxH * shrink));
        if (raster == null || w != bufW || h != bufH) {
            raster = new ModelRaster(w, h);
            bufW = w;
            bufH = h;
            dirty = true;
        }
        if (!dirty) {
            return;
        }
        dirty = false;
        int code = view.highlightHit;
        int previewDoc = ModelRaster.isHit(code) ? ModelRaster.docOf(code) : 0;
        int[] before = pasteMode && ModelRaster.isHit(code) && previewDoc < docs.size()
                ? applyPreview(previewDoc, pasteWrites(previewDoc, ModelRaster.pixelOf(code) % 64, ModelRaster.pixelOf(code) / 64, faceRect(code)))
                : null;
        int moveDoc = drag == Drag.MOVE && ModelRaster.isHit(moveTo) ? ModelRaster.docOf(moveTo) : -1;
        int[] moved = moveDoc < 0 || moveDoc >= docs.size() ? null : applyPreview(moveDoc, moveWrites());
        raster.render(docs, view, sel);
        if (moved != null) {
            endPreview(moveDoc, moved);
        }
        endPreview(previewDoc, before);
        GuiImages.Tex made = GuiImages.registerRaw(raster.color, w, h);
        if (made == null) {
            try {
                BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, w, h, raster.color, 0, w);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(image, "png", out);
                made = GuiImages.register(out.toByteArray(), w, h);
            } catch (IOException | RuntimeException ignored) {
            }
        }
        if (made != null) {
            GuiImages.release(tex);
            tex = made;
        }
    }

    private int codeAt(double mx, double my) {
        if (raster == null || mx < vpX || my < vpY || mx >= vpX + vpW || my >= vpY + vpH) {
            return -1;
        }
        int bx = (int) ((mx - vpX) / vpW * bufW);
        int by = (int) ((my - vpY) / vpH * bufH);
        if (bx < 0 || by < 0 || bx >= bufW || by >= bufH) {
            return -1;
        }
        return raster.hit[by * bufW + bx];
    }

    private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawScreen(g, mouseX, mouseY, partialTick);
        drawTips(g, mouseX, mouseY);
        CursorHover.update(this, mouseX, mouseY, modal == Modal.NONE && overEditorControl(mouseX, mouseY), false);
    }

    private Button skinViewButton;

    private void drawTips(GuiGraphicsExtractor g, int mx, int my) {
        for (Object[] entry : iconButtons) {
            Button b = (Button) entry[0];
            if (modalWidgets.isEmpty() && mx >= b.getX() && mx < b.getX() + b.getWidth() && my >= b.getY() && my < b.getY() + b.getHeight()) {
                caldoris.hearth.client.HomeStyle.tip(g, this.font, (String) entry[2], TOOL_TIPS.get((String) entry[2]), mx, my, this.width, this.height);
            }
        }
        for (Object[] entry : hints) {
            Button b = (Button) entry[0];
            if (modalWidgets.isEmpty() && mx >= b.getX() && mx < b.getX() + b.getWidth() && my >= b.getY() && my < b.getY() + b.getHeight()) {
                caldoris.hearth.client.HomeStyle.tip(g, this.font, (String) entry[1], (String) entry[2], mx, my, this.width, this.height);
            }
        }
        Button view = skinViewButton;
        if (view != null && modalWidgets.contains(view) && mx >= view.getX() && mx < view.getX() + view.getWidth()
                && my >= view.getY() && my < view.getY() + view.getHeight()) {
            caldoris.hearth.client.HomeStyle.tip(g, this.font, capes ? "Cape view" : "Skin view", "3D model: paint on the turning model. Skin file: the flat picture the skin "
                    + "is saved as, with every open skin side by side.", mx, my, this.width, this.height);
        }
    }

    private boolean overEditorControl(double mx, double my) {
        if (onWheel(mx, my, false)) {
            return true;
        }
        if (inFinePanel(mx, my)) {
            if (fineBigRadius() > 0 && onWheel(mx, my, true)) {
                return true;
            }
            return fineRowAt(mx, my) >= 0 && mx >= fineLeft() + FINE_BAR_X - 2 && mx < fineLeft() + FINE_BAR_X + FINE_BAR_W + 2;
        }
        int paletteRx = this.width - RIGHT_W - 4;
        for (int i = 0; i < 15; i++) {
            int cx = paletteRx + (i % 5) * 14;
            int cy = paletteTop() + (i / 5) * 14;
            if (mx >= cx && mx < cx + 12 && my >= cy && my < cy + 12) {
                return true;
            }
        }
        for (Area area : layerAreas) {
            if (mx >= area.x() && mx < area.x() + area.w() && my >= area.y() && my < area.y() + area.h()) {
                return true;
            }
        }
        for (Area area : partAreas) {
            if (mx >= area.x() && mx < area.x() + area.w() && my >= area.y() && my < area.y() + area.h()) {
                return true;
            }
        }
        for (Area area : skinLabels) {
            if (mx >= area.x() && mx < area.x() + area.w() && my >= area.y() && my < area.y() + area.h()) {
                return true;
            }
        }
        if (fineOpen) {
            if (fineBigRadius() > 0 && onWheel(mx, my, true)) {
                return true;
            }
            return fineRowAt(mx, my) >= 0 && mx >= fineLeft() + FINE_BAR_X - 2 && mx < fineLeft() + FINE_BAR_X + FINE_BAR_W + 2;
        }
        return false;
    }

    private boolean onWheel(double mx, double my, boolean big) {
        double dist = Math.hypot(mx - wheelCx(big), my - wheelCy(big));
        return (dist >= wheelIn(big) - 1 && dist <= wheelOut(big) + 2)
                || (Math.abs(mx - wheelCx(big)) <= wheelSquare(big) / 2.0 + 1 && Math.abs(my - wheelCy(big)) <= wheelSquare(big) / 2.0 + 1);
    }

    private void drawScreen(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        lastShownMillis = System.currentTimeMillis();
        if (!status.equals(timedStatus)) {
            timedStatus = status;
            statusSince = lastShownMillis;
        }
        boolean pasting = status.endsWith("(Esc cancels).");
        if (pasting ? !pasteMode : statusColor != YELLOW && lastShownMillis - statusSince > 4000) {
            status = "";
        }
        int hovered = modal == Modal.NONE && drag == Drag.NONE && !fileView() ? codeAt(mouseX, mouseY) : -1;
        if (hovered != view.highlightHit) {
            view.highlightHit = hovered;
            dirty = true;
        }
        if (view.hoverStyle != cfg.hoverStyle || view.outlineOnly != (outlineOnly || cfg.outlineSelection)) {
            view.hoverStyle = cfg.hoverStyle;
            view.outlineOnly = outlineOnly || cfg.outlineSelection;
            dirty = true;
        }
        if (view.grid != cfg.showGrid) {
            view.grid = cfg.showGrid;
            dirty = true;
        }
        long nowMs = System.currentTimeMillis();
        if (!docs.isEmpty() && nowMs - lastAutosave > 3000) {
            lastAutosave = nowMs;
            int hash = workspaceHash();
            if (hash != savedHash) {
                savedHash = hash;
                EditorWorkspace.save(docs, active, capes);
            }
        }
        if (!fileView()) {
            refreshImage();
        }

        outline(g, vpX - 1, vpY - 1, vpW + 2, vpH + 2, 0x66FFFFFF);
        if (docs.isEmpty()) {
            center(g, loadingFirst ? "Loading your " + noun() + "..." : "No " + noun() + " open - use File > Open from Computer", vpY + vpH / 2, GRAY);
        } else if (fileView()) {
            int over = pasteMode && modal == Modal.NONE ? fileDocAt(mouseX, mouseY) : -1;
            int[] before = over < 0 ? null : applyPreview(over, pasteWrites(over, fileTexelX(over, mouseX), fileTexelY(mouseY), null));
            boolean clipped = GuiImages.clipBegin(g, vpX, vpY, vpX + vpW, vpY + vpH);
            drawFileView(g, mouseX, mouseY);
            if (clipped) {
                GuiImages.clipEnd(g);
            }
            endPreview(over, before);
        } else if (!GuiImages.draw(g, tex, vpX, vpY, vpW, vpH)) {
            center(g, tex == null ? "Preparing the model..." : "Can't show the model here", vpY + vpH / 2, GRAY);
        }
        if (!fileView()) {
            skinLabels.clear();
        }
        for (int i = 0; i < docs.size() && !fileView(); i++) {
            double off = capes ? -ModelRaster.offsetX(i, docs.size()) : ModelRaster.offsetX(i, docs.size());
            double scale = bufH * 0.82 / 32.0 * view.zoom;
            int lx = vpX + (int) Math.round((bufW / 2.0 + Math.cos(Math.toRadians(view.yaw)) * off * scale + view.panX) / bufW * vpW);
            String label = String.valueOf(i + 1);
            int lw = this.font.width(label);
            boolean over = mouseX >= lx - 10 && mouseX < lx + 10 && mouseY >= vpY + vpH - 14 && mouseY < vpY + vpH - 2;
            g.text(this.font, label, lx - lw / 2, vpY + vpH - 12, i == active ? YELLOW : (over ? WHITE : GRAY), true);
            skinLabels.add(new Area(i, lx - 10, vpY + vpH - 14, 20, 12));
        }

        drawColorPicker(g);
        int rx = this.width - RIGHT_W - 4;
        int top = paletteTop();
        for (int i = 0; i < 15; i++) {
            int cx = rx + (i % 5) * 14;
            int cy = top + (i / 5) * 14;
            if (cfg.palette[i] != 0) {
                g.fill(cx, cy, cx + 12, cy + 12, cfg.palette[i]);
            } else {
                outline(g, cx, cy, 12, 12, 0x44FFFFFF);
            }
            if (i == cfg.selectedSlot) {
                outline(g, cx - 1, cy - 1, 14, 14, WHITE);
            }
        }
        drawLayersAndParts(g, rx, mouseX, mouseY);
        if (capes) {
            drawPreview(g);
        }
        drawFinePanel(g);

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (!status.isEmpty()) {
            g.text(this.font, status, 4 + 254, 8, statusColor, true);

        }
    }

    private void drawLayersAndParts(GuiGraphicsExtractor g, int rx, int mouseX, int mouseY) {
        layerAreas.clear();
        partAreas.clear();
        int y = layersTop();
        if (capes) {
            drawCapeParts(g, rx, y);
            return;
        }
        if (cfg.allowLayerToggle) {
            String[] names = {"Body", "Outer layer"};
            boolean[] on = {view.showBase, view.showOuter};
            boolean tight = y + 64 > this.height;
            if (tight) {
                names = new String[]{"Body", "Outer"};
            }
            int wide = tight ? RIGHT_W / 2 - 1 : RIGHT_W;
            for (int i = 0; i < 2; i++) {
                int left = tight ? rx + i * (RIGHT_W / 2 + 1) : rx;
                g.fill(left, y, left + wide, y + 12, fileView() || on[i] ? ORANGE : 0xFF555555);
                g.text(this.font, names[i], left + (wide - this.font.width(names[i])) / 2, y + 2, WHITE, false);
                if (!fileView()) {
                    layerAreas.add(new Area(i, left, y, wide, 12));
                }
                y += tight ? 0 : 14;
            }
            y += tight ? 14 : 2;
        }
        if (cfg.allowPartToggles) {
            int cx = rx + RIGHT_W / 2;
            boolean slim = !docs.isEmpty() && doc().slim;
            int armW = slim ? 6 : 8;
            int[][] boxes = {
                    {-8, 0, 16, 16}, {-8, 19, 16, 24}, {-11 - armW, 19, armW, 24}, {11, 19, armW, 24}, {-9, 46, 8, 24}, {2, 46, 8, 24}};
            if (y + 70 > this.height) {
                int arm = armW / 2;
                boxes = new int[][]{
                        {-4, 0, 8, 8}, {-4, 9, 8, 12}, {-5 - arm, 9, arm, 12}, {5, 9, arm, 12}, {-4, 22, 4, 12}, {1, 22, 4, 12}};
            }
            for (int p = 0; p < 6; p++) {
                int bx = cx + boxes[p][0];
                int by = y + boxes[p][1];
                outline(g, bx, by, boxes[p][2], boxes[p][3], fileView() || view.partVisible[p] ? ORANGE : OFF);
                if (fileView()) {
                    continue;
                }
                partAreas.add(new Area(p, bx, by, boxes[p][2], boxes[p][3]));
            }
        }
    }

    private Area elytraToggle;

    private void drawCapeParts(GuiGraphicsExtractor g, int rx, int y) {
        elytraToggle = null;
        if (!CapeDraw.ELYTRA) {
            return;
        }
        g.fill(rx, y, rx + RIGHT_W, y + 12, elytra ? 0xFF00AAAA : 0xFF555555);
        String title = "Elytra Mode";
        g.text(this.font, title, rx + (RIGHT_W - this.font.width(title)) / 2, y + 2, WHITE, false);
        elytraToggle = new Area(0, rx, y, RIGHT_W, 12);
        int top = y + 14;
        int size = this.height - top >= 33 ? 2 : 1;
        int[] icon = CapeDraw.elytraIcon();
        for (int side = 0; side < 2; side++) {
            int part = (side == 0 ? PlayerGeometry.Part.LEFT_ARM : PlayerGeometry.Part.RIGHT_ARM).ordinal();
            boolean on = view.partVisible[part] || fileView();
            int left = rx + RIGHT_W / 2 - 8 * size - 1 + side * (8 * size + 2);
            for (int i = 0; icon != null && i < 256; i++) {
                if ((i % 16 < 8) != (side == 0) || (icon[i] >>> 24) < 16) {
                    continue;
                }
                int color = on ? 0xFF000000 | icon[i] : 0xFF000000 | ((icon[i] >> 2) & 0x3F3F3F);
                int px = left + (i % 16 - side * 8) * size;
                int py = top + i / 16 * size;
                g.fill(px, py, px + size, py + size, color);
            }
            if (!fileView()) {
                partAreas.add(new Area(part, left, top, 8 * size, 16 * size));
            }
        }
    }

    private void drawPreview(GuiGraphicsExtractor g) {
        if (previewArea == null || docs.isEmpty() || modal != Modal.NONE) {
            return;
        }
        int x0 = previewArea.x();
        int y0 = previewArea.y();
        int x1 = x0 + previewArea.w();
        int y1 = y0 + previewArea.h();
        outline(g, x0, y0, previewArea.w(), previewArea.h(), 0x66FFFFFF);
        if (playerSkin == null) {
            return;
        }
        SkinDoc current = doc();
        int stamp = java.util.Arrays.hashCode(current.pixels);
        if (wornPng == null || stamp != wornStamp && stroke == null) {
            try {
                wornPng = current.capePng();
                wornStamp = stamp;
            } catch (IOException e) {
                return;
            }
        }
        float sway = 14.0F * (float) Math.sin(System.nanoTime() / 900_000_000.0);
        if (!elytra) {
            SkinModelRenderer.draw(g, playerSkin, playerSlim, wornPng, x0 + 1, y0 + 1, x1 - 1, y1 - 1, sway, 15);
        } else if (!SkinModelRenderer.drawElytra(g, playerSkin, playerSlim, wornPng, x0 + 1, y0 + 1, x1 - 1, y1 - 1, sway, 15)) {
            CapeDraw.draw(g, playerSkin, wornPng, true, playerSlim, Math.toRadians(sway), x0, y0, x1 - x0, y1 - y0);
        }
    }

    private void center(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.text(this.font, text, vpX + (vpW - this.font.width(text)) / 2, y, color, true);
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
            if (modal == Modal.SKIN_MENU) {
                closeModal();
            }
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        lastMouseX = event.x();
        lastMouseY = event.y();

        if (capes && elytraToggle != null && elytraToggle.contains(event.x(), event.y())) {
            elytra = !elytra;
            clearSelection();
            dirty = true;
            rebuild();
            return true;
        }

        if (inFinePanel(event.x(), event.y())) {
            int row = fineRowAt(event.x(), event.y());
            if (event.button() == 0 && row >= 0 && event.x() >= fineLeft() + FINE_BAR_X - 2 && event.x() < fineLeft() + FINE_BAR_X + FINE_BAR_W + 2) {
                fineSlider = row;
                drag = Drag.SLIDER;
                setFineFromMouse(row, event.x());
            } else if (event.button() == 0 && fineBigRadius() > 0) {
                wheelPress(event.x(), event.y(), true);
            }
            return true;
        }

        for (Area label : skinLabels) {
            if (label.contains(event.x(), event.y())) {
                if (event.button() == 1) {
                    menuDoc = label.id();
                    menuX = (int) event.x();
                    menuY = (int) event.y();
                    openModal(Modal.SKIN_MENU);
                } else if (event.button() == 0) {
                    active = label.id();
                    rebuild();
                }
                return true;
            }
        }
        if (event.button() == 0) {
            for (Area area : layerAreas) {
                if (area.contains(event.x(), event.y())) {
                    if (area.id() == 0) {
                        view.showBase = !view.showBase;
                    } else {
                        view.showOuter = !view.showOuter;
                    }
                    dirty = true;
                    return true;
                }
            }
            for (Area area : partAreas) {
                if (area.contains(event.x(), event.y())) {
                    view.partVisible[area.id()] = !view.partVisible[area.id()];
                    dirty = true;
                    return true;
                }
            }
            if (wheelPress(event.x(), event.y(), false)) {
                return true;
            }
            int rx = this.width - RIGHT_W - 4;
            for (int i = 0; i < 15; i++) {
                int cx = rx + (i % 5) * 14;
                int cy = paletteTop() + (i / 5) * 14;
                if (event.x() >= cx && event.x() < cx + 12 && event.y() >= cy && event.y() < cy + 12) {
                    cfg.selectedSlot = i;
                    if (cfg.palette[i] == 0) {
                        commitColor();
                    } else {
                        loadColor(cfg.palette[i]);
                        commitColor();
                    }
                    return true;
                }
            }
        }

        if (event.x() < vpX || event.x() >= vpX + vpW || event.y() < vpY || event.y() >= vpY + vpH) {
            return false;
        }
        if (fileView()) {
            if (doubleClick && event.button() == 0 && tool == Tool.SELECT && !pasteMode && fileDocAt(event.x(), event.y()) >= 0) {
                int doc = fileDocAt(event.x(), event.y());
                selectPart(doc, clamp63(fileTexelY(event.y())) * 64 + clamp63(fileTexelX(doc, event.x())),
                        selectLock || (event.modifiers() & (2 | 8)) != 0);
                drag = Drag.NONE;
                rebuild();
                return true;
            }
            return fileMousePressed(event);
        }
        int code = codeAt(event.x(), event.y());
        boolean overModel = ModelRaster.isHit(code);
        boolean ctrl = selectLock || (event.modifiers() & (2 | 8)) != 0;
        if (!overModel && tool == Tool.SELECT && !sel.isEmpty() && !ctrl) {
            clearSelection();
            rebuild();
        }
        boolean shift = (event.modifiers() & 1) != 0;
        if (event.button() == 1) {
            if (!overModel && cfg.rightDragPans) {
                drag = Drag.PAN;
            }
            return true;
        }
        if (event.button() != 0) {
            return false;
        }
        if ((shift && cfg.shiftLeftRotates) || !overModel) {
            drag = Drag.ROTATE;
            return true;
        }
        if (pasteMode) {
            pasteAt(code);
            pasteMode = (event.modifiers() & 1) != 0;
            rebuild();
            return true;
        }
        if (tool == Tool.SELECT && doubleClick) {
            selectPart(ModelRaster.docOf(code), ModelRaster.pixelOf(code), ctrl);
            rebuild();
            return true;
        }
        if (tool == Tool.SELECT && !ctrl && sel.get(ModelRaster.docOf(code) * 4096 + ModelRaster.pixelOf(code))) {
            moveFrom = code;
            moveTo = code;
            drag = Drag.MOVE;
            return true;
        }
        if (tool == Tool.SELECT) {
            int[] r = faceRect(code);
            int pixel = ModelRaster.pixelOf(code);
            selStart = new int[]{ModelRaster.docOf(code), ModelRaster.boxOf(code), ModelRaster.faceOf(code), pixel % 64 - r[0], pixel / 64 - r[1]};
            if (!ctrl) {
                sel.clear();
                pixelHsb.clear();
            }
            selRemoving = ctrl && sel.get(ModelRaster.docOf(code) * 4096 + pixel);
            selBase = (BitSet) sel.clone();
            updateSelection(code);
            drag = Drag.SELECT;
            dirty = true;
            rebuild();
            return true;
        }
        beginStroke();
        applyTool(code);
        drag = tool == Tool.PICKER ? Drag.NONE : Drag.PAINT;
        if (drag == Drag.NONE) {
            stroke = null;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (drag == Drag.NONE) {
            return super.mouseDragged(event, dragX, dragY);
        }
        double dx = event.x() - lastMouseX;
        double dy = event.y() - lastMouseY;
        if (drag == Drag.FILE_PAN || drag == Drag.FILE_PAINT || drag == Drag.FILE_SELECT || drag == Drag.FILE_MOVE) {
            fileMouseDragged(event, dx, dy);
            lastMouseX = event.x();
            lastMouseY = event.y();
            return true;
        }
        switch (drag) {
            case ROTATE: {
                view.yaw += dx * 0.8;
                view.pitch = Math.max(-89, Math.min(89, view.pitch + dy * 0.8));
                dirty = true;
            } break;
            case PAN: {
                view.panX += dx * bufW / (double) vpW;
                view.panY += dy * bufH / (double) vpH;
                dirty = true;
            } break;
            case PAINT: {
                int steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dy)));
                for (int i = 1; i <= steps; i++) {
                    applyTool(codeAt(lastMouseX + dx * i / steps, lastMouseY + dy * i / steps));
                }
            } break;
            case SELECT: updateSelection(codeAt(event.x(), event.y())); break;
            case MOVE: {
                int over = codeAt(event.x(), event.y());
                boolean copies = (event.modifiers() & 1) != 0;
                if (over != moveTo || copies != moveCopies) {
                    moveTo = over;
                    moveCopies = copies;
                    dirty = true;
                }
            } break;
            case HUE:
            case SV: pickerPointer(event.x(), event.y()); break;
            case SLIDER: setFineFromMouse(fineSlider, event.x()); break;
            default: {
            } break;
        }
        lastMouseX = event.x();
        lastMouseY = event.y();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (drag == Drag.NONE) {
            return super.mouseReleased(event);
        }
        if (drag == Drag.PAINT) {
            endStroke();
        } else if (drag == Drag.SELECT) {
            rebuild();
        } else if (drag == Drag.MOVE) {
            finishMove((event.modifiers() & 1) != 0);
        } else if (drag == Drag.FILE_PAINT || drag == Drag.FILE_SELECT || drag == Drag.FILE_MOVE) {
            fileMouseReleased(event);
        }
        drag = Drag.NONE;
        saveIfDirty();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modal == Modal.SEND && verticalAmount != 0) {
            sendScroll = Math.max(0, sendScroll - (int) Math.signum(verticalAmount));
            rebuild();
            return true;
        }
        int fineRow = modal == Modal.NONE ? fineRowAt(mouseX, mouseY) : -1;
        if (fineRow >= 0 && verticalAmount != 0) {
            nudgeFine(fineRow, verticalAmount > 0 ? 1 : -1);
            return true;
        }
        if (inFinePanel(mouseX, mouseY)) {
            return true;
        }
        if (fileView() && modal == Modal.NONE && mouseX >= vpX && mouseX < vpX + vpW && mouseY >= vpY && mouseY < vpY + vpH && verticalAmount != 0) {
            int z = fileZoom();
            fileZoomOverride = Math.max(1, Math.min(16, z + ((verticalAmount > 0 ? 1 : -1) * (cfg.invertZoom ? -1 : 1))));
            return true;
        }
        if (modal == Modal.NONE && mouseX >= vpX && mouseX < vpX + vpW && mouseY >= vpY && mouseY < vpY + vpH && verticalAmount != 0) {
            double direction = (verticalAmount > 0 ? 1 : -1) * (cfg.invertZoom ? -1 : 1);
            view.zoom = Math.max(0.35, Math.min(8.0, view.zoom * Math.pow(1.12, direction)));
            dirty = true;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void runAction(String id) {
        switch (id) {
            case "pencil": chooseTool(Tool.PENCIL); break;
            case "eraser": chooseTool(Tool.ERASER); break;
            case "fill": chooseTool(Tool.FILL); break;
            case "picker": chooseTool(Tool.PICKER); break;
            case "select": {
                if (cfg.allowSelection) {
                    chooseTool(Tool.SELECT);
                }
            } break;
            case "mirror": {
                if (cfg.allowMirror) {
                    mirror = !mirror;
                    rebuild();
                }
            } break;
            case "layers": {
                if (cfg.allowLayerToggle) {
                    cycleLayers();
                }
            } break;
            default: {
            } break;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean control = (event.modifiers() & (2 | 8)) != 0;
        if (rebinding != null) {
            if (key != 256) {
                cfg.keys.put(rebinding, key);
                cfg.save();
            }
            rebinding = null;
            rebuild();
            return true;
        }
        if (this.getFocused() instanceof EditBox) {
            if (key == 256 && modal != Modal.NONE) {
                closeModal();
                return true;
            }
            if (key == 256) {
                this.setFocused(null);
                return true;
            }
            return super.keyPressed(event);
        }
        if (key == 256) {
            if (pasteMode) {
                pasteMode = false;
                dirty = true;
                rebuild();
                return true;
            }
            if (modal != Modal.NONE) {
                closeModal();
                return true;
            }
            if (!sel.isEmpty()) {
                clearSelection();
                rebuild();
                return true;
            }
            return super.keyPressed(event);
        }
        if (modal == Modal.NONE) {
            if (control && key == 90) {
                undo();
                return true;
            }
            if (control && key == 89) {
                redo();
                return true;
            }
            if (control && key == 67 && cfg.allowSelection) {
                copySelection();
                return true;
            }
            if (control && key == 88 && cfg.allowSelection) {
                cutSelection();
                return true;
            }
            if (control && key == 86 && cfg.allowSelection) {
                startPaste();
                return true;
            }
            if ((key == 261 || key == 259) && !sel.isEmpty() && cfg.allowSelection) {
                deleteSelection();
                return true;
            }
            if (!control) {
                for (Map.Entry<String, Integer> entry : cfg.keys.entrySet()) {
                    if (entry.getValue() == key) {
                        runAction(entry.getKey());
                        return true;
                    }
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        cfg.save();
        EditorWorkspace.save(docs, active, capes);
        if (shutdownHook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
            }
            shutdownHook = null;
        }
        GuiImages.release(tex);
        tex = null;
        GuiImages.release(wheelTex[0]);
        GuiImages.release(wheelTex[1]);
        wheelTex[0] = null;
        wheelTex[1] = null;
        for (int i = 0; i < fileTex.length; i++) {
            GuiImages.release(fileTex[i]);
            fileTex[i] = null;
        }
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
