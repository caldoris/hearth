package caldoris.hearth.client.screen;


import caldoris.hearth.util.Compat;
import caldoris.hearth.client.CursorHover;
import caldoris.hearth.skin.CapeService;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.cape.Capes;
import caldoris.hearth.cape.CapeShelf;
import caldoris.hearth.client.CapeDraw;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.skin.SkinLibrary;
import caldoris.hearth.skin.SkinLibrary.LibrarySkin;
import caldoris.hearth.skin.SkinModelRenderer;
import caldoris.hearth.skin.SkinPreview;
import caldoris.hearth.skin.SkinUploader;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.EditBox;
import caldoris.hearth.compat.Renderable;
import caldoris.hearth.compat.GuiEventListener;
import caldoris.hearth.compat.Screen;
import caldoris.hearth.compat.MouseButtonEvent;
import caldoris.hearth.compat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SkinLibraryScreen extends Screen {
    private enum Modal {NONE, EDIT, NEW}

    private enum Tab {SKIN, CAPE}

    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GOLD = 0xFF3F9595;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MODAL_WIDTH = 250;

    private final Screen parent;

    private Tab tab = Tab.SKIN;
    private int savedSkinSelected;
    private int savedCapeSelected;
    private CapeService.Wardrobe wardrobe;
    private boolean capesLoading;
    private boolean capesStale = true;
    private String capeLoadError;
    private Tab hoveredTab;
    private boolean autoImportTried;
    private boolean fetchingCurrent;

    private List<LibrarySkin> skins;
    private boolean loading;
    private String loadError;
    private int selected;
    private String activeTextureId;
    private boolean activeSkinFetched;
    private boolean initialPositionDone;
    private long skinsReadyNanos;
    private boolean busy;
    private String statusMessage = "";
    private int statusColor = WHITE;
    private final Map<String, SkinPreview> flatPreviews = new HashMap<>();

    private float scrollPos;
    private float velocity;
    private Integer glideTarget;
    private boolean dragging;
    private boolean dragMoved;
    private double dragStartX;
    private float dragStartPos;
    private double lastDragX;
    private long lastDragNanos;
    private long lastFrameNanos;
    private boolean needsRebuild;
    private static final float FLING_BOOST = 1.6F;
    private static final float FLING_FRICTION = 2.0F;
    private static final float EDGE_SPRING = 70.0F;
    private static final float EDGE_DAMPING = 16.7F;
    private static final float EDGE_DRAG_RESISTANCE = 0.35F;

    private Modal modal = Modal.NONE;
    private String editNameDraft = "";
    private SkinUploader.Model editModel = SkinUploader.Model.CLASSIC;
    private boolean confirmDelete;
    private Path newPath;
    private SkinUploader.ValidSkin newSkin;
    private String newProblem;
    private SkinUploader.Model newModel = SkinUploader.Model.CLASSIC;
    private String newNameDraft = "";
    private String newAppliedUrl;
    private boolean browsing;
    private String modalStatus = "";
    private int modalStatusColor = WHITE;

    private static final class ApplyResult {
        private final boolean ok;
        private final String message;
        private final int color;
        private final String skinUrl;

        public ApplyResult(boolean ok, String message, int color, String skinUrl) {
            this.ok = ok;
            this.message = message;
            this.color = color;
            this.skinUrl = skinUrl;
        }

        public boolean ok() { return ok; }

        public String message() { return message; }

        public int color() { return color; }

        public String skinUrl() { return skinUrl; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ApplyResult)) return false;
            ApplyResult that = (ApplyResult) o;
            return ok == that.ok && java.util.Objects.equals(message, that.message) && color == that.color && java.util.Objects.equals(skinUrl, that.skinUrl);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { ok, message, color, skinUrl });
        }

        @Override
        public String toString() {
            return "ApplyResult[" + "ok=" + ok + ", " + "message=" + message + ", " + "color=" + color + ", " + "skinUrl=" + skinUrl + "]";
        }
    }

    public SkinLibraryScreen(Screen parent) {
        super(Component.literal("Skins"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rebuild();
        if (skins == null && !loading) {
            loadLibrary();
        }
        refreshActiveSkin();
        if (tab == Tab.CAPE && capesStale && !capesLoading) {
            loadCapes();
        }
    }

    @Override
    public void removed() {
        SkinModelRenderer.releaseAll();
        super.removed();
    }

    private void loadLibrary() {
        loading = true;
        loadError = null;
        rebuild();
        Thread thread = new Thread(() -> {
            List<LibrarySkin> loaded = null;
            String error = null;
            try {
                loaded = SkinLibrary.list();
            } catch (Exception e) {
                error = "Couldn't load your skin library (" + e.getMessage() + "). It needs the Social connection to be working.";
            }
            List<LibrarySkin> finalLoaded = loaded;
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                loading = false;
                loadError = finalError;
                if (finalLoaded != null && finalLoaded.isEmpty() && !autoImportTried) {
                    autoImportTried = true;
                    loading = true;
                    rebuild();
                    importCurrentSkin();
                    return;
                }
                if (finalLoaded != null) {
                    skins = new ArrayList<>(finalLoaded);
                    if (tab == Tab.SKIN) {
                        selected = Math.max(0, Math.min(selected, skins.size() - 1));
                        scrollPos = selected;
                    }
                    skinsReadyNanos = System.nanoTime();
                }
                rebuild();
            });
        }, "hearth-skin-library-load");
        thread.setDaemon(true);
        thread.start();
    }

    private void importCurrentSkin() {
        Thread thread = new Thread(() -> {
            LibrarySkin added = null;
            try {
                CapeService.CurrentSkin current = CapeService.currentSkin();
                if (current != null) {
                    added = SkinLibrary.add("Current Skin", current.slim() ? SkinUploader.Model.SLIM : SkinUploader.Model.CLASSIC,
                            current.png(), current.url());
                }
            } catch (Exception e) {
            }
            LibrarySkin finalAdded = added;
            Minecraft.getInstance().execute(() -> {
                skins = new ArrayList<>();
                if (finalAdded != null) {
                    skins.add(finalAdded);
                    activeTextureId = SkinUploader.textureId(finalAdded.mojangUrl());
                }
                loading = false;
                skinsReadyNanos = System.nanoTime();
                if (tab == Tab.SKIN) {
                    selected = 0;
                    scrollPos = 0;
                }
                rebuild();
            });
        }, "hearth-skin-import-current");
        thread.setDaemon(true);
        thread.start();
    }

    private void useCurrentSkin() {
        if (fetchingCurrent || busy || browsing) {
            return;
        }
        fetchingCurrent = true;
        modalStatus = "Getting the skin you're wearing...";
        modalStatusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            CapeService.CurrentSkin current = null;
            String failure = null;
            try {
                current = CapeService.currentSkin();
                if (current == null) {
                    failure = "Your account doesn't have a skin set.";
                }
            } catch (CapeService.CapeException e) {
                failure = e.getMessage();
            } catch (RuntimeException e) {
                failure = "Something went wrong: " + e;
            }
            CapeService.CurrentSkin finalCurrent = current;
            String finalFailure = failure;
            Minecraft.getInstance().execute(() -> {
                fetchingCurrent = false;
                if (finalFailure != null || finalCurrent == null) {
                    modalStatus = finalFailure == null ? "Couldn't get your current skin." : finalFailure;
                    modalStatusColor = RED;
                    rebuild();
                    return;
                }
                try {
                    Path directory = Files.createTempDirectory("hearth-current-skin");
                    Path file = directory.resolve("Current Skin.png");
                    Files.write(file, finalCurrent.png());
                    directory.toFile().deleteOnExit();
                    file.toFile().deleteOnExit();
                    setNewFile(file);
                    newModel = finalCurrent.slim() ? SkinUploader.Model.SLIM : SkinUploader.Model.CLASSIC;
                    newAppliedUrl = finalCurrent.url();
                    modalStatus = "";
                } catch (IOException e) {
                    modalStatus = "Couldn't prepare your current skin: " + e.getMessage();
                    modalStatusColor = RED;
                }
                rebuild();
            });
        }, "hearth-skin-current");
        thread.setDaemon(true);
        thread.start();
    }

    private void refreshActiveSkin() {
        Thread thread = new Thread(() -> {
            SkinUploader.UploadOutcome active = SkinUploader.fetchActiveSkin();
            String textureId = active != null && active.confirmed() ? SkinUploader.textureId(active.skinUrl()) : null;
            Minecraft.getInstance().execute(() -> {
                activeTextureId = textureId;
                activeSkinFetched = true;
                rebuild();
            });
        }, "hearth-active-skin");
        thread.setDaemon(true);
        thread.start();
    }

    private boolean isApplied(LibrarySkin skin) {
        String own = SkinUploader.textureId(skin.mojangUrl());
        return activeTextureId != null && own != null && own.equals(activeTextureId);
    }

    private int centerHeight() {
        return Math.max(80, Math.min(Math.min((int) (this.height * 0.40F), this.width / 5), 190));
    }

    private int centerX() {
        return this.width / 2;
    }

    private int centerY() {
        return (int) (this.height * 0.45F);
    }

    private float sizeFactor(float offset) {
        float d = Math.abs(offset);
        if (d <= 1) {
            return 1.0F + (0.78F - 1.0F) * d;
        }
        if (d <= 2) {
            return 0.78F + (0.58F - 0.78F) * (d - 1);
        }
        if (d <= 3) {
            return 0.58F + (0.42F - 0.58F) * (d - 2);
        }
        return Math.max(0.0F, 0.42F * (1.0F - (d - 3.0F) / 0.4F));
    }

    private float slotDistance(float offset) {
        float d = Math.abs(offset);
        float c = centerHeight();
        float distance;
        if (d <= 1) {
            distance = c * d;
        } else if (d <= 2) {
            distance = c + (c * 1.72F - c) * (d - 1);
        } else {
            distance = c * 1.72F + (c * 0.68F) * (d - 2);
        }
        return Math.signum(offset) * distance;
    }

    private int[] slotBox(float offset) {
        int c = centerHeight();
        int h = Math.max(2, (int) (c * sizeFactor(offset)));
        int w = (int) (h * 0.75F);
        int x = centerX() + Math.round(slotDistance(offset)) - w / 2;
        int y = centerY() - h / 2;
        return new int[]{x, y, x + w, y + h};
    }

    private int lightFor(float offset) {
        float d = Math.min(2.0F, Math.abs(offset));
        return Math.round(15.0F - 11.0F * (d / 2.0F));
    }

    private float pixelsPerSkin() {
        return centerHeight();
    }

    private int belowModelsY() {
        return centerY() + centerHeight() / 2 + 8;
    }

    private void rebuild() {
        clearWidgets();
        int cx = centerX();

        if (modal == Modal.EDIT) {
            buildEditModal();
            return;
        }
        if (modal == Modal.NEW) {
            buildNewModal();
            return;
        }

        addButton(cx - 72, this.height - 28, 144, "Back", button -> onClose());
        if (tab == Tab.SKIN) {
            addButton(8, 8, 74, "Skin Editor", button -> Minecraft.getInstance().setScreenAndShow(new SkinEditorScreen(this)));
        }

        if (tab == Tab.CAPE) {
            addButton(8, 8, 74, "Cape Editor", button -> Minecraft.getInstance().setScreenAndShow(CapeEditorScreen.open(this)));
            Button wings = CapeDraw.ELYTRA ? addButton(this.width - 52, 8, 20, "", button -> {
                elytraView = !elytraView;
                rebuild();
            }) : null;
            Button gear = addButton(this.width - 28, 8, 20, "", button -> Minecraft.getInstance().setScreenAndShow(
                    new CapeProvidersScreen(this, () -> {
                        capesStale = true;
                    })));
            addRenderableOnly((Renderable) (g, mouseX, mouseY, pt) -> {
                drawCapeIcons(g, wings, gear, mouseX, mouseY);
            });
            buildCapeButtons();
            return;
        }

        if (loadError != null) {
            addButton(cx - 72, centerY() - 10, 144, "Try Again", button -> loadLibrary());
            return;
        }
        if (skins == null || !initialPositionDone) {
            return;
        }

        boolean hasSkins = !skins.isEmpty();
        int y = belowModelsY();
        if (hasSkins) {
            LibrarySkin current = skins.get(selected);

            Button apply = addButton(cx - 72, y, 70, "Apply", button -> applySelected());
            apply.active = !busy && !isApplied(current);
            Button edit = addButton(cx + 2, y, 70, "Edit", button -> openEdit());
            edit.active = !busy;
            y += BUTTON_HEIGHT + 4;
        }
        Button newSkin = addButton(cx - 72, y, 144, "New Skin", button -> openNew(null));
        newSkin.active = !busy;
    }

    private Button addButton(int x, int y, int w, String label, Button.OnPress onPress) {
        Button button = Button.builder(Component.literal(label), onPress).bounds(x, y, w, BUTTON_HEIGHT).build();
        return addOurWidget(button);
    }

    private <T extends GuiEventListener & Renderable> T addOurWidget(T widget) {
        return addRenderableWidget(widget);
    }

    private int modalLeft() {
        return (this.width - MODAL_WIDTH) / 2;
    }

    private int modalTop(int modalHeight) {
        return Math.max(8, (this.height - modalHeight) / 2);
    }

    private void buildEditModal() {
        int px = modalLeft() + 10;
        int py = modalTop(132);
        int inner = MODAL_WIDTH - 20;

        EditBox nameBox = new EditBox(this.font, px, py + 24, inner, 20, Component.literal("Skin name"));
        nameBox.setMaxLength(SkinLibrary.MAX_NAME_LENGTH);
        nameBox.setValue(editNameDraft);
        nameBox.setResponder(text -> editNameDraft = text);
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
        addOurWidget(nameBox);
        this.setFocused(nameBox);

        Button arms = addButton(px, py + 50, inner, "Arm style: " + editModel.label(), button -> {
            editModel = editModel.other();
            rebuild();
        });
        arms.active = !busy;

        Button delete = addButton(px, py + 76, inner, confirmDelete ? "Click again to delete this skin" : "Delete Skin", button -> deleteSelected());
        delete.active = !busy;

        int half = (inner - 7) / 2;
        Button done = addButton(px, py + 104, half, "Done", button -> finishEdit());
        done.active = !busy;
        addButton(px + half + 7, py + 104, half, "Cancel", button -> closeModal());
    }

    private void buildNewModal() {
        int px = modalLeft() + 10;
        int py = modalTop(172);
        int inner = MODAL_WIDTH - 20;

        int half = (inner - 6) / 2;
        Button choose = addButton(px, py + 24, half, browsing ? "Waiting..." : "Choose File...", button -> browse());
        choose.active = !browsing && !busy && !fetchingCurrent;
        Button current = addButton(px + half + 6, py + 24, half, fetchingCurrent ? "Getting skin..." : "Use Current Skin", button -> useCurrentSkin());
        current.active = !browsing && !busy && !fetchingCurrent;

        Button arms = addButton(px, py + 62, inner, "Arm style: " + newModel.label(), button -> {
            newModel = newModel.other();
            newAppliedUrl = null;
            rebuild();
        });
        arms.active = !busy;

        EditBox nameBox = new EditBox(this.font, px, py + 88, inner, 20, Component.literal("Skin name"));
        nameBox.setMaxLength(SkinLibrary.MAX_NAME_LENGTH);
        nameBox.setHint(Component.literal(newPath != null ? defaultNameFor(newPath) : "Skin name"));
        nameBox.setValue(newNameDraft);
        nameBox.setResponder(text -> newNameDraft = text);
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
        addOurWidget(nameBox);

        int third = (inner - 14) / 3;
        Button apply = addButton(px, py + 142, third, "Apply", button -> applyNew());
        apply.active = newSkin != null && !busy;
        Button save = addButton(px + third + 7, py + 142, third, "Save", button -> saveNew());
        save.active = newSkin != null && !busy;
        addButton(px + 2 * (third + 7), py + 142, third, "Cancel", button -> closeModal());
    }

    private static final int TAB_Y = 14;
    private static final int TAB_PAD = 12;
    private static final int TAB_GAP = 2 * TAB_PAD + 10;

    private int tabWidth(Tab t) {
        return this.font.width(t == Tab.SKIN ? "Skin" : "Cape");
    }

    private int tabX(Tab t) {
        int total = tabWidth(Tab.SKIN) + TAB_GAP + tabWidth(Tab.CAPE);
        int start = centerX() - total / 2;
        return t == Tab.SKIN ? start : start + tabWidth(Tab.SKIN) + TAB_GAP;
    }

    private Tab tabAt(double mouseX, double mouseY) {
        if (mouseY < TAB_Y - 3 || mouseY > TAB_Y + 13) {
            return null;
        }
        for (Tab t : Tab.values()) {
            if (mouseX >= tabX(t) - TAB_PAD && mouseX <= tabX(t) + tabWidth(t) + TAB_PAD) {
                return t;
            }
        }
        return null;
    }

    private void drawTabs(GuiGraphicsExtractor graphics) {
        for (Tab t : Tab.values()) {
            String label = t == Tab.SKIN ? "Skin" : "Cape";
            int color = t == hoveredTab ? YELLOW : (t == tab ? WHITE : GRAY);
            int x = tabX(t);
            graphics.text(this.font, label, x, TAB_Y, color, true);
            graphics.fill(x - TAB_PAD, TAB_Y + 10, x + tabWidth(t) + TAB_PAD, TAB_Y + 12, color);
        }
    }

    private void switchTab(Tab target) {
        if (target == tab || busy) {
            return;
        }
        if (tab == Tab.SKIN) {
            savedSkinSelected = selected;
        } else {
            savedCapeSelected = selected;
        }
        tab = target;
        selected = tab == Tab.SKIN ? savedSkinSelected : savedCapeSelected;
        scrollPos = selected;
        glideTarget = null;
        velocity = 0;
        dragging = false;
        statusMessage = "";
        if (tab == Tab.CAPE && capesStale && !capesLoading) {
            loadCapes();
        }
        rebuild();
    }

    private int count() {
        if (tab == Tab.CAPE) {
            return wardrobe == null ? 0 : wardrobe.capes().size();
        }
        return skins == null ? 0 : skins.size();
    }

    private boolean hasItems() {
        return count() > 0;
    }

    private int capeLoad;

    private void loadCapes() {
        capesLoading = true;
        capeLoadError = null;
        int current = ++capeLoad;
        rebuild();
        Thread thread = new Thread(() -> {
            CapeService.Wardrobe loaded = null;
            String error = null;
            try {
                loaded = CapeService.load();
            } catch (CapeService.CapeException e) {
                error = e.getMessage();
            } catch (RuntimeException e) {
                error = "Something went wrong loading your capes: " + e;
            }
            CapeService.Wardrobe base = loaded;
            if (base != null) {
                Minecraft.getInstance().execute(() -> {
                    if (current == capeLoad) {
                        showCapes(base);
                    }
                });
                loaded = withHearthCapes(base);
            }
            CapeService.Wardrobe finalLoaded = loaded;
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                if (current != capeLoad) {
                    return;
                }
                capesLoading = false;
                capeLoadError = finalError;
                if (finalLoaded != null) {
                    CapeService.OwnedCape shown = wardrobe == null || selected < 0 || selected >= wardrobe.capes().size()
                            ? null : wardrobe.capes().get(selected);
                    showCapes(finalLoaded);
                    for (int i = 0; shown != null && i < finalLoaded.capes().size(); i++) {
                        if (tab == Tab.CAPE && finalLoaded.capes().get(i).id().equals(shown.id()) && !shown.active()) {
                            selected = i;
                            scrollPos = i;
                        }
                    }
                }
                rebuild();
            });
        }, "hearth-cape-load");
        thread.setDaemon(true);
        thread.start();
    }

    private boolean elytraView;
    private void drawCapeIcons(GuiGraphicsExtractor g, Button wings, Button gear, int mouseX, int mouseY) {
        int[] icon = wings == null ? null : CapeDraw.elytraIcon();
        for (int i = 0; icon != null && i < icon.length; i++) {
            if ((icon[i] >>> 24) < 16) {
                continue;
            }
            int light = (((icon[i] >> 16) & 255) + ((icon[i] >> 8) & 255) + (icon[i] & 255)) / 3;
            int bright = Math.min(255, 70 + light * 3 / 2);
            int color = elytraView ? 0xFF000000 | (bright * 170 / 255 << 8) | bright * 170 / 255
                    : 0xFF000000 | (bright << 16) | (bright << 8) | bright;
            int px = wings.getX() + 2 + i % 16;
            int py = wings.getY() + 2 + i / 16;
            g.fill(px, py, px + 1, py + 1, color);
        }
        for (int row = 0; row < SocialScreen.GEAR_ART.length; row++) {
            for (int col = 0; col < SocialScreen.GEAR_ART[row].length(); col++) {
                char mark = SocialScreen.GEAR_ART[row].charAt(col);
                if (mark != '.') {
                    g.fill(gear.getX() + 4 + col, gear.getY() + 3 + row, gear.getX() + 5 + col, gear.getY() + 4 + row,
                            mark == 'W' ? 0xFFA8A8A8 : 0xFF3F3F3F);
                }
            }
        }
        if (mouseY >= 8 && mouseY < 28 && mouseX >= (wings == null ? gear : wings).getX() && mouseX < gear.getX() + 20) {
            boolean overGear = mouseX >= gear.getX();
            HomeStyle.tip(g, this.font, overGear ? "Cape providers" : "Elytra view",
                    overGear ? "Choose whose capes you see." : "Shows your capes as elytras.", mouseX, mouseY, this.width, this.height);
        }
    }

    private static CapeService.Wardrobe withHearthCapes(CapeService.Wardrobe wardrobe) {
        byte[] own = Capes.own();
        List<CapeService.OwnedCape> capes = new ArrayList<>();
        for (CapeService.OwnedCape cape : wardrobe.capes()) {
            capes.add(new CapeService.OwnedCape(cape.id(), cape.name(), own == null && cape.active(), cape.png()));
        }
        boolean listed = false;
        try {
            for (CapeShelf.Saved saved : CapeShelf.list()) {
                boolean worn = !listed && java.util.Arrays.equals(own, saved.png);
                listed |= worn;
                capes.add(new CapeService.OwnedCape("library:" + saved.id, saved.name + " - Hearth", worn, saved.png));
            }
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't load the cape library: " + e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (own != null && !listed) {
            capes.add(new CapeService.OwnedCape("hearth", "My cape - Hearth", true, own));
        }
        for (java.util.Map.Entry<String, byte[]> found
                : Capes.found(PlayerIdentity.localUuid(), PlayerIdentity.localUsername()).entrySet()) {
            capes.add(new CapeService.OwnedCape("provider:" + found.getKey(), "Cape - " + found.getKey(), false, found.getValue()));
        }
        return new CapeService.Wardrobe(wardrobe.skinPng(), wardrobe.slim(), capes);
    }

    private void showCapes(CapeService.Wardrobe loaded) {
        capesLoading = false;
        wardrobe = loaded;
        capesStale = false;
        int active = 0;
        for (int i = 0; i < loaded.capes().size(); i++) {
            if (loaded.capes().get(i).active()) {
                active = i;
            }
        }
        savedCapeSelected = active;
        if (tab == Tab.CAPE) {
            selected = active;
            scrollPos = active;
            glideTarget = null;
            velocity = 0;
        }
        rebuild();
    }

    private void buildCapeButtons() {
        int cx = centerX();
        if (capeLoadError != null) {
            addButton(cx - 72, centerY() - 10, 144, "Try Again", button -> loadCapes());
            return;
        }
        if (wardrobe == null || wardrobe.capes().size() <= 1) {
            return;
        }
        CapeService.OwnedCape current = wardrobe.capes().get(Math.max(0, Math.min(selected, wardrobe.capes().size() - 1)));
        Button apply = addButton(cx - 36, belowModelsY(), 72, "Apply", button -> applyCape());
        apply.active = !busy && !current.active() && !current.id().startsWith("provider:");
        if (current.id().startsWith("library:") || current.id().equals("hearth")) {
            String plain = current.name().substring(0, Math.max(0, current.name().length() - " - Hearth".length()));
            addButton(cx + 40, belowModelsY(), 44, "Edit", button -> Minecraft.getInstance().setScreenAndShow(
                    new CapeEditDialog(this, current.id(), plain, current.png(), () -> {
                        capesStale = true;
                    })));
        }
    }

    private void applyCape() {
        if (wardrobe == null || wardrobe.capes().size() <= 1 || busy) {
            return;
        }
        CapeService.OwnedCape cape = wardrobe.capes().get(selected);
        busy = true;
        statusMessage = cape.id().isEmpty() ? "Taking your cape off..." : "Putting on your cape...";
        statusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            String error = null;
            try {
                if (cape.id().startsWith("library:")) {
                    Capes.publish(PlayerIdentity.localUuid(), cape.png());
                } else if (cape.id().isEmpty()) {
                    CapeService.hide();
                } else {
                    CapeService.apply(cape.id());
                }
                if (!cape.id().startsWith("library:") && Capes.own() != null) {
                    Capes.publish(PlayerIdentity.localUuid(), null);
                }
            } catch (CapeService.CapeException e) {
                error = e.getMessage();
            } catch (java.io.IOException | RuntimeException e) {
                error = "Something went wrong: " + e;
            } catch (InterruptedException e) {
                error = "Stopped.";
            }
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                if (finalError == null) {
                    List<CapeService.OwnedCape> updated = new ArrayList<>();
                    for (CapeService.OwnedCape other : wardrobe.capes()) {
                        updated.add(new CapeService.OwnedCape(other.id(), other.name(), other.id().equals(cape.id()), other.png()));
                    }
                    wardrobe = new CapeService.Wardrobe(wardrobe.skinPng(), wardrobe.slim(), updated);
                    statusMessage = "Applied! Rejoin a server to see it (singleplayer needs a full game restart).";
                    statusColor = GREEN;
                } else {
                    statusMessage = finalError;
                    statusColor = RED;
                }
                rebuild();
            });
        }, "hearth-cape-apply");
        thread.setDaemon(true);
        thread.start();
    }

    private void drawCapeTab(GuiGraphicsExtractor graphics) {
        if (capeLoadError != null) {
            drawWrapped(graphics, capeLoadError, centerY() - 40, RED);
            return;
        }
        if (wardrobe == null) {
            centered(graphics, "Loading your capes...", centerY(), GRAY);
            return;
        }
        if (wardrobe.skinPng() == null) {
            drawWrapped(graphics, "Couldn't load the skin you're wearing, so there's nothing to hang a cape on.", centerY() - 20, RED);
            return;
        }
        List<CapeService.OwnedCape> capes = wardrobe.capes();
        if (capes.size() <= 1) {
            int[] box = slotBox(0.0F);
            float sway = 14.0F * (float) Math.sin(System.nanoTime() / 900_000_000.0);
            if (!elytraView) {
                SkinModelRenderer.draw(graphics, wardrobe.skinPng(), wardrobe.slim(), box[0], box[1], box[2], box[3], sway, 15);
            } else if (!SkinModelRenderer.drawElytra(graphics, wardrobe.skinPng(), wardrobe.slim(), null, box[0], box[1], box[2],
                    box[3], sway, 15)) {
                CapeDraw.draw(graphics, wardrobe.skinPng(), null, true, wardrobe.slim(), Math.toRadians(sway), box[0], box[1],
                        box[2] - box[0], box[3] - box[1]);
            }
            centered(graphics, "You don't own any capes", box[1] - 14, GRAY);
            return;
        }

        List<Integer> visible = new ArrayList<>();
        for (int index = 0; index < capes.size(); index++) {
            if (Math.abs(index - scrollPos) <= 3.4F) {
                visible.add(index);
            }
        }
        visible.sort((a, b) -> Float.compare(Math.abs(b - scrollPos), Math.abs(a - scrollPos)));

        for (int index : visible) {
            float offset = index - scrollPos;
            int[] box = slotBox(offset);
            if (box[3] - box[1] < 4) {
                continue;
            }
            float sway = 14.0F * (float) Math.sin(System.nanoTime() / 900_000_000.0) * Math.max(0.0F, 1.0F - Math.abs(offset));
            if (elytraView) {
                if (!SkinModelRenderer.drawElytra(graphics, wardrobe.skinPng(), wardrobe.slim(), capes.get(index).png(),
                        box[0], box[1], box[2], box[3], sway, lightFor(offset))) {
                    CapeDraw.draw(graphics, wardrobe.skinPng(), capes.get(index).png(), true, wardrobe.slim(),
                            Math.toRadians(sway), box[0], box[1], box[2] - box[0], box[3] - box[1]);
                }
                continue;
            }
            boolean drawn = SkinModelRenderer.draw(graphics, wardrobe.skinPng(), wardrobe.slim(), capes.get(index).png(),
                    box[0], box[1], box[2], box[3], sway, lightFor(offset));
            if (!drawn) {
                graphics.text(this.font, "?", (box[0] + box[2]) / 2 - 2, (box[1] + box[3]) / 2 - 4, RED, true);
            }
        }

        CapeService.OwnedCape current = capes.get(Math.max(0, Math.min(selected, capes.size() - 1)));
        int[] centerBox = slotBox(0.0F);
        String label = current.name() + (current.active() ? " - Applied" : "");
        centered(graphics, fit(label, Math.max(160, this.width / 2)), centerBox[1] - 16, current.active() ? GOLD : WHITE);
        centered(graphics, (selected + 1) + " / " + capes.size(), centerBox[1] - 28, GRAY);
    }

    private void glideTo(int index) {
        if (!hasItems()) {
            return;
        }
        glideTarget = Math.max(0, Math.min(count() - 1, index));
        velocity = 0;
        statusMessage = "";
    }

    private void glideBy(int delta) {
        int from = glideTarget != null ? glideTarget : selected;
        glideTo(from + delta);
    }

    private void jumpTo(int index) {
        selected = Math.max(0, Math.min(count() - 1, index));
        scrollPos = selected;
        glideTarget = null;
        velocity = 0;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modal == Modal.NONE && hasItems() && !busy && verticalAmount != 0) {
            glideBy(verticalAmount > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (modal == Modal.NONE && event.button() == 0 && tabAt(event.x(), event.y()) != null) {
            switchTab(tabAt(event.x(), event.y()));
            return true;
        }
        if (modal == Modal.NONE && hasItems() && !busy && event.button() == 0) {
            int half = centerHeight() / 2 + 12;
            if (event.y() >= centerY() - half && event.y() <= centerY() + half) {
                dragging = true;
                dragMoved = false;
                dragStartX = event.x();
                dragStartPos = scrollPos;
                lastDragX = event.x();
                lastDragNanos = System.nanoTime();
                velocity = 0;
                glideTarget = null;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!dragging) {
            return super.mouseDragged(event, dragX, dragY);
        }
        if (Math.abs(event.x() - dragStartX) > 4) {
            dragMoved = true;
        }
        long now = System.nanoTime();
        double seconds = (now - lastDragNanos) / 1.0e9;
        if (seconds > 0.001) {
            double instant = (-(event.x() - lastDragX) / pixelsPerSkin()) / seconds;
            velocity = (float) (0.55 * velocity + 0.45 * instant);
            lastDragX = event.x();
            lastDragNanos = now;
        }
        float target = dragStartPos - (float) ((event.x() - dragStartX) / pixelsPerSkin());
        float last = count() - 1;
        if (target < 0.0F) {
            target = target * EDGE_DRAG_RESISTANCE;
        } else if (target > last) {
            target = last + (target - last) * EDGE_DRAG_RESISTANCE;
        }
        scrollPos = Math.max(-1.2F, Math.min(last + 1.2F, target));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging) {
            return super.mouseReleased(event);
        }
        dragging = false;
        if (!dragMoved) {
            velocity = 0;
            int index = indexAtX(event.x());
            if (index >= 0) {
                glideTo(index);
            }
        } else if (System.nanoTime() - lastDragNanos > 90_000_000L) {
            velocity = 0;
        } else {
            velocity *= FLING_BOOST;
        }
        return true;
    }

    private int indexAtX(double x) {
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int index = 0; index < count(); index++) {
            float offset = index - scrollPos;
            if (Math.abs(offset) > 3.0F) {
                continue;
            }
            double distance = Math.abs(centerX() + slotDistance(offset) - x);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = index;
            }
        }
        return best;
    }

    private void placeOnAppliedSkin() {
        if (skins == null || initialPositionDone || tab != Tab.SKIN) {
            return;
        }
        boolean waitedLong = System.nanoTime() - skinsReadyNanos > 3_000_000_000L;
        if (!skins.isEmpty() && !activeSkinFetched && !waitedLong) {
            return;
        }
        if (!skins.isEmpty()) {
            int index = 0;
            for (int i = 0; i < skins.size(); i++) {
                if (isApplied(skins.get(i))) {
                    index = i;
                    break;
                }
            }
            jumpTo(index);
        }
        initialPositionDone = true;
        needsRebuild = true;
    }

    private void advanceCarousel(float seconds) {
        int count = count();
        if (count == 0) {
            scrollPos = 0;
            return;
        }
        float last = count - 1;
        if (!dragging) {
            if (scrollPos < 0.0F || scrollPos > last) {
                float bound = scrollPos < 0.0F ? 0.0F : last;
                float overshoot = scrollPos - bound;
                velocity += (-EDGE_SPRING * overshoot - EDGE_DAMPING * velocity) * seconds;
                scrollPos += velocity * seconds;
                glideTarget = null;
                if (Math.abs(scrollPos - bound) < 0.004F && Math.abs(velocity) < 0.05F) {
                    scrollPos = bound;
                    velocity = 0;
                }
            } else if (glideTarget != null) {
                float difference = glideTarget - scrollPos;
                scrollPos += difference * Math.min(1.0F, 10.0F * seconds);
                if (Math.abs(difference) < 0.004F) {
                    scrollPos = glideTarget;
                    glideTarget = null;
                }
                velocity = 0;
            } else if (Math.abs(velocity) > 0.35F) {
                scrollPos += velocity * seconds;
                velocity *= (float) Math.exp(-FLING_FRICTION * seconds);
            } else {
                velocity = 0;
                float target = Math.max(0, Math.min(last, Math.round(scrollPos)));
                float difference = target - scrollPos;
                scrollPos += difference * Math.min(1.0F, 12.0F * seconds);
                if (Math.abs(difference) < 0.004F) {
                    scrollPos = target;
                }
            }
        }
        int nearest = Math.max(0, Math.min(count - 1, Math.round(scrollPos)));
        if (nearest != selected) {
            selected = nearest;
            needsRebuild = true;
        }
    }

    private void applySelected() {
        LibrarySkin skin = skins.get(selected);
        busy = true;
        statusMessage = "Uploading your skin to Mojang...";
        statusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            ApplyResult result = performApply(skin.png(), skin.model());
            if (result.ok() && result.skinUrl() != null) {
                try {
                    SkinLibrary.setMojangUrl(skin.id(), result.skinUrl());
                } catch (Exception ignored) {
                }
            }
            Minecraft.getInstance().execute(() -> {
                busy = false;
                statusMessage = result.message();
                statusColor = result.color();
                if (result.ok() && result.skinUrl() != null) {
                    activeTextureId = SkinUploader.textureId(result.skinUrl());
                    capesStale = true;
                    replaceSkin(skin.id(), skin.withMojangUrl(result.skinUrl()));
                }
                rebuild();
            });
        }, "hearth-skin-apply");
        thread.setDaemon(true);
        thread.start();
    }

    private void openEdit() {
        LibrarySkin skin = skins.get(selected);
        modal = Modal.EDIT;
        editNameDraft = skin.name();
        editModel = skin.model();
        confirmDelete = false;
        modalStatus = "";
        rebuild();
    }

    private void finishEdit() {
        LibrarySkin skin = skins.get(selected);
        String newName = SkinLibrary.cleanName(editNameDraft, skin.name());
        boolean renamed = !newName.equals(skin.name());
        boolean modelChanged = editModel != skin.model();
        if (!renamed && !modelChanged) {
            closeModal();
            return;
        }
        busy = true;
        modalStatus = "Saving...";
        modalStatusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            String error = null;
            try {
                if (renamed) {
                    SkinLibrary.rename(skin.id(), newName);
                }
                if (modelChanged) {
                    SkinLibrary.setModel(skin.id(), editModel);
                }
            } catch (Exception e) {
                error = "That didn't save (" + e.getMessage() + ").";
            }
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                if (finalError != null) {
                    modalStatus = finalError;
                    modalStatusColor = RED;
                    rebuild();
                    return;
                }
                LibrarySkin updated = skin.withName(newName);
                if (modelChanged) {
                    updated = updated.withModel(editModel).withMojangUrl(null);
                }
                replaceSkin(skin.id(), updated);
                closeModal();
            });
        }, "hearth-skin-edit");
        thread.setDaemon(true);
        thread.start();
    }

    private void deleteSelected() {
        if (!confirmDelete) {
            confirmDelete = true;
            rebuild();
            return;
        }
        LibrarySkin skin = skins.get(selected);
        busy = true;
        modalStatus = "Deleting...";
        modalStatusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            String error = null;
            try {
                SkinLibrary.delete(skin.id());
            } catch (Exception e) {
                error = "That didn't delete (" + e.getMessage() + ").";
            }
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                if (finalError != null) {
                    modalStatus = finalError;
                    modalStatusColor = RED;
                    confirmDelete = false;
                    rebuild();
                    return;
                }
                skins.removeIf(s -> s.id().equals(skin.id()));
                if (!skins.isEmpty()) {
                    jumpTo(selected);
                }
                statusMessage = "Deleted \"" + skin.name() + "\".";
                statusColor = GREEN;
                closeModal();
            });
        }, "hearth-skin-delete");
        thread.setDaemon(true);
        thread.start();
    }

    private void replaceSkin(String id, LibrarySkin updated) {
        for (int i = 0; i < skins.size(); i++) {
            if (skins.get(i).id().equals(id)) {
                skins.set(i, updated);
                return;
            }
        }
    }

    private void openNew(Path file) {
        modal = Modal.NEW;
        newPath = null;
        newSkin = null;
        newProblem = null;
        newNameDraft = "";
        newAppliedUrl = null;
        modalStatus = "";
        if (file != null) {
            setNewFile(file);
        } else {
            rebuild();
        }
    }

    private void setNewFile(Path file) {
        newPath = file;
        newSkin = null;
        newProblem = null;
        newAppliedUrl = null;
        modalStatus = "";
        try {
            newSkin = SkinUploader.validate(file);
        } catch (SkinUploader.SkinProblemException e) {
            newProblem = e.getMessage();
        }
        rebuild();
    }

    private static String defaultNameFor(Path file) {
        return SkinLibrary.cleanName(file.getFileName().toString().replaceFirst("(?i)\\.png$", ""), "My skin");
    }

    private void browse() {
        if (browsing || busy) {
            return;
        }
        browsing = true;
        rebuild();
        Thread thread = new Thread(() -> {
            String chosen = null;
            String failure = null;
            try {
                chosen = caldoris.hearth.util.FilePicker.open("Choose a skin (PNG)");
            } catch (Throwable t) {
                failure = "Couldn't open the file window here - drag the skin file onto the game instead.";
            }
            final String chosenPath = chosen;
            final String failureMessage = failure;
            Minecraft.getInstance().execute(() -> {
                browsing = false;
                if (failureMessage != null) {
                    modalStatus = failureMessage;
                    modalStatusColor = RED;
                    rebuild();
                } else if (chosenPath != null && !Compat.isBlank(chosenPath)) {
                    setNewFile(Compat.path(chosenPath));
                } else {
                    rebuild();
                }
            });
        }, "hearth-file-dialog");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (paths.isEmpty() || busy || skins == null || tab != Tab.SKIN || modal == Modal.EDIT) {
            return;
        }
        if (modal == Modal.NEW) {
            setNewFile(paths.get(0));
        } else {
            openNew(paths.get(0));
        }
    }

    private void applyNew() {
        if (newSkin == null || busy) {
            return;
        }
        SkinUploader.ValidSkin skin = newSkin;
        SkinUploader.Model model = newModel;
        busy = true;
        modalStatus = "Uploading your skin to Mojang...";
        modalStatusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            ApplyResult result = performApply(skin.bytes(), model);
            Minecraft.getInstance().execute(() -> {
                busy = false;
                modalStatus = result.message();
                modalStatusColor = result.color();
                if (result.ok() && result.skinUrl() != null) {
                    newAppliedUrl = result.skinUrl();
                    activeTextureId = SkinUploader.textureId(result.skinUrl());
                    capesStale = true;
                }
                rebuild();
            });
        }, "hearth-skin-apply-new");
        thread.setDaemon(true);
        thread.start();
    }

    private void saveNew() {
        if (newSkin == null || busy) {
            return;
        }
        SkinUploader.ValidSkin skin = newSkin;
        SkinUploader.Model model = newModel;
        String name = SkinLibrary.cleanName(newNameDraft, defaultNameFor(newPath));
        String appliedUrl = newAppliedUrl;
        busy = true;
        modalStatus = "Saving to your library...";
        modalStatusColor = YELLOW;
        rebuild();
        Thread thread = new Thread(() -> {
            LibrarySkin saved = null;
            String error = null;
            try {
                saved = SkinLibrary.add(name, model, skin.bytes(), appliedUrl);
            } catch (SkinLibrary.LibraryException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = "Couldn't save it (" + e.getMessage() + "). Saving needs the Social connection to be working.";
            }
            LibrarySkin finalSaved = saved;
            String finalError = error;
            Minecraft.getInstance().execute(() -> {
                busy = false;
                if (finalError != null) {
                    modalStatus = finalError;
                    modalStatusColor = RED;
                    rebuild();
                    return;
                }
                skins.add(finalSaved);
                glideTo(skins.size() - 1);
                statusMessage = "Saved \"" + finalSaved.name() + "\" to your library.";
                statusColor = GREEN;
                closeModal();
            });
        }, "hearth-skin-save");
        thread.setDaemon(true);
        thread.start();
    }

    private void closeModal() {
        modal = Modal.NONE;
        modalStatus = "";
        confirmDelete = false;
        rebuild();
    }

    private static ApplyResult performApply(byte[] png, SkinUploader.Model model) {
        try {
            SkinUploader.UploadOutcome outcome = SkinUploader.upload(new SkinUploader.ValidSkin(null, png, 64, 64), model);
            if (!outcome.confirmed()) {
                return new ApplyResult(true, "Mojang accepted the skin but didn't say which is active. Rejoin to check.", YELLOW, null);
            }
            return new ApplyResult(true, "Applied! Rejoin a server to see it (singleplayer needs a full game restart).", GREEN, outcome.skinUrl());
        } catch (SkinUploader.UploadException e) {
            return new ApplyResult(false, e.getMessage(), RED, null);
        } catch (RuntimeException e) {
            return new ApplyResult(false, "Something went wrong: " + e, RED, null);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        drawScreen(graphics, mouseX, mouseY, partialTick);
        updateCursor(mouseX, mouseY);
    }

    private void updateCursor(int mouseX, int mouseY) {
        CursorHover.update(this, mouseX, mouseY, modal == Modal.NONE && tabAt(mouseX, mouseY) != null, false);
    }

    private void drawScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        float seconds = lastFrameNanos == 0 ? 0.0F : Math.min(0.1F, (now - lastFrameNanos) / 1.0e9F);
        lastFrameNanos = now;
        placeOnAppliedSkin();
        advanceCarousel(seconds);
        if (needsRebuild) {
            needsRebuild = false;
            rebuild();
        }

        if (tab == Tab.CAPE) {
            drawCapeTab(graphics);
        } else if (loadError != null) {
            drawWrapped(graphics, loadError, centerY() - 40, RED);
        } else if (skins == null || !initialPositionDone) {
            centered(graphics, "Loading your skin library...", centerY(), GRAY);
        } else if (skins.isEmpty()) {
            drawEmptySlot(graphics);
        } else {
            drawCarousel(graphics);
        }

        hoveredTab = modal == Modal.NONE ? tabAt(mouseX, mouseY) : null;
        drawTabs(graphics);

        if (modal != Modal.NONE) {
            graphics.fill(0, 0, this.width, this.height, 0xA0000000);
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        if (modal == Modal.EDIT) {
            int py = modalTop(132);
            centered(graphics, "Edit Skin", py + 8, WHITE);
            drawWrapped(graphics, modalStatus, py + 136, modalStatusColor);
        } else if (modal == Modal.NEW) {
            int py = modalTop(172);
            centered(graphics, "New Skin", py + 8, WHITE);
            drawNewModalTexts(graphics, py);
        } else {
            int y = this.height - 42;
            List<String> lines = wrap(statusMessage, Math.min(this.width - 20, 360));
            y -= (lines.size() - 1) * 10;
            for (String line : lines) {
                centered(graphics, line, y, statusColor);
                y += 10;
            }
        }
    }

    private void drawNewModalTexts(GuiGraphicsExtractor graphics, int py) {
        if (newPath == null) {
            centered(graphics, "Or drag a skin file onto the game", py + 48, GRAY);
        } else if (newProblem != null) {
            centered(graphics, fit(newPath.getFileName().toString(), MODAL_WIDTH - 20), py + 48, WHITE);
        } else if (newSkin != null) {
            centered(graphics, fit(newPath.getFileName().toString(), MODAL_WIDTH - 20) + "  -  "
                    + newSkin.width() + "x" + newSkin.height() + " OK", py + 48, GREEN);
        }
        drawWrapped(graphics, newProblem != null && modalStatus.isEmpty() ? newProblem : modalStatus, py + 112,
                newProblem != null && modalStatus.isEmpty() ? RED : modalStatusColor);
    }

    private void drawEmptySlot(GuiGraphicsExtractor graphics) {
        int[] box = slotBox(0.0F);
        int w = box[2] - box[0];
        int h = box[3] - box[1];
        graphics.fill(box[0] + w / 6, box[1] + h / 8, box[2] - w / 6, box[3] - h / 8, 0x30FFFFFF);
        centered(graphics, "[+]", centerY() - 4, GRAY);
        centered(graphics, "No saved skins yet", box[1] - 14, GRAY);
    }

    private void drawCarousel(GuiGraphicsExtractor graphics) {
        List<Integer> visible = new ArrayList<>();
        for (int index = 0; index < skins.size(); index++) {
            if (Math.abs(index - scrollPos) <= 3.4F) {
                visible.add(index);
            }
        }
        visible.sort((a, b) -> Float.compare(Math.abs(b - scrollPos), Math.abs(a - scrollPos)));

        for (int index : visible) {
            float offset = index - scrollPos;
            LibrarySkin skin = skins.get(index);
            int[] box = slotBox(offset);
            if (box[3] - box[1] < 4) {
                continue;
            }
            float sway = 14.0F * (float) Math.sin(System.nanoTime() / 900_000_000.0) * Math.max(0.0F, 1.0F - Math.abs(offset));
            boolean drawn = SkinModelRenderer.draw(graphics, skin.png(), skin.model() == SkinUploader.Model.SLIM,
                    box[0], box[1], box[2], box[3], 180.0F + sway, lightFor(offset));
            if (!drawn) {
                drawFlat(graphics, skin, box);
            }
        }

        LibrarySkin current = skins.get(selected);
        int[] centerBox = slotBox(0.0F);
        String label = current.name() + (isApplied(current) ? " - Applied" : "");
        centered(graphics, fit(label, Math.max(160, this.width / 2)), centerBox[1] - 16, isApplied(current) ? GOLD : WHITE);
        centered(graphics, (selected + 1) + " / " + skins.size(), centerBox[1] - 28, GRAY);
    }

    private void drawFlat(GuiGraphicsExtractor graphics, LibrarySkin skin, int[] box) {
        String key = skin.id() + ":" + skin.model().apiName();
        SkinPreview preview = flatPreviews.computeIfAbsent(key,
                k -> SkinPreview.of(skin.png(), skin.model() == SkinUploader.Model.SLIM));
        if (preview == null) {
            graphics.text(this.font, "?", (box[0] + box[2]) / 2 - 2, (box[1] + box[3]) / 2 - 4, RED, true);
            return;
        }
        int scale = Math.max(1, (box[3] - box[1]) / SkinPreview.HEIGHT);
        preview.draw(graphics, (box[0] + box[2]) / 2 - SkinPreview.WIDTH * scale / 2,
                (box[1] + box[3]) / 2 - SkinPreview.HEIGHT * scale / 2, scale);
    }

    private void centered(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.text(this.font, text, (this.width - this.font.width(text)) / 2, y, color, true);
    }

    private void drawWrapped(GuiGraphicsExtractor graphics, String text, int y, int color) {
        for (String line : wrap(text, Math.min(this.width - 20, MODAL_WIDTH - 10 + (modal == Modal.NONE ? 120 : 0)))) {
            centered(graphics, line, y, color);
            y += 10;
        }
    }

    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String shortened = text;
        while (shortened.length() > 1 && this.font.width(shortened + "...") > maxWidth) {
            shortened = shortened.substring(0, shortened.length() - 1);
        }
        return shortened + "...";
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null || Compat.isBlank(text)) {
            return lines;
        }
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = (line.length() == 0) ? word : line + " " + word;
            if (!(line.length() == 0) && this.font.width(candidate) > maxWidth) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!(line.length() == 0)) {
            lines.add(line.toString());
        }
        return lines;
    }

    @Override
    public void onClose() {
        if (modal != Modal.NONE && !busy) {
            closeModal();
            return;
        }
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
