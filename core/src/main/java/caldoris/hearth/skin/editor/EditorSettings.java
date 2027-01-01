package caldoris.hearth.skin.editor;

import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class EditorSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static EditorSettings instance;

    public Map<String, Integer> keys = new LinkedHashMap<>();

    public boolean shiftLeftRotates = false;
    public boolean rightDragPans = true;
    public boolean pickerSwitchesBack = true;
    public boolean invertZoom = false;

    public boolean allowSelection = true;
    public boolean allowMirror = true;
    public boolean allowPartToggles = true;
    public boolean allowLayerToggle = true;
    public boolean allowMultiSkin = true;
    public boolean allowSaturation = true;
    public boolean showGrid = false;
    public int hoverStyle = 0;
    public boolean outlineSelection = false;
    public boolean pasteClears = false;
    public boolean capeFileView = false;
    public boolean fileView = false;

    public int[] palette = {0xFF000000, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    public int selectedSlot = 0;
    public int currentColor = 0xFF000000;
    public int version = 2;

    public static final String[][] ACTIONS = {
            {"pencil", "Pencil"}, {"eraser", "Eraser"}, {"fill", "Fill bucket"}, {"picker", "Color picker"},
            {"select", "Select area"}, {"mirror", "Toggle mirror"}, {"layers", "Cycle layers"}};

    private static Map<String, Integer> defaults() {
        Map<String, Integer> k = new LinkedHashMap<>();
        k.put("pencil", 66);
        k.put("eraser", 69);
        k.put("fill", 71);
        k.put("picker", 73);
        k.put("select", 77);
        k.put("mirror", 82);
        k.put("layers", 76);
        return k;
    }

    private static Path file() {
        return Platform.get().configDir().resolve("hearth").resolve("skin-editor.json");
    }

    public static synchronized EditorSettings get() {
        if (instance == null) {
            try {
                if (Files.exists(file())) {
                    instance = GSON.fromJson(Compat.readString(file()), EditorSettings.class);
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[Hearth] Couldn't read the skin editor settings: " + e);
            }
            if (instance == null) {
                instance = new EditorSettings();
            }
            Map<String, Integer> defaults = defaults();
            if (instance.keys == null) {
                instance.keys = new LinkedHashMap<>();
            }
            for (Map.Entry<String, Integer> entry : defaults.entrySet()) {
                instance.keys.putIfAbsent(entry.getKey(), entry.getValue());
            }
            if (instance.palette == null || instance.palette.length != 15 || instance.version < 2) {
                EditorSettings fresh = new EditorSettings();
                instance.palette = fresh.palette;
                instance.currentColor = fresh.currentColor;
                instance.selectedSlot = 0;
                instance.version = 2;
            }
            instance.selectedSlot = Math.max(0, Math.min(14, instance.selectedSlot));
            instance.allowSelection = true;
            instance.allowMirror = true;
            instance.allowPartToggles = true;
            instance.allowLayerToggle = true;
            instance.allowMultiSkin = true;
            instance.allowSaturation = true;
        }
        return instance;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Compat.writeString(file(), GSON.toJson(this));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the skin editor settings: " + e);
        }
    }

    public static String keyName(int key) {
        if (key >= 65 && key <= 90) {
            return String.valueOf((char) key);
        }
        if (key >= 48 && key <= 57) {
            return String.valueOf((char) key);
        }
        switch (key) {
            case 32: return "Space";
            case 258: return "Tab";
            case 261: return "Delete";
            case 259: return "Backspace";
            case 262: return "Right";
            case 263: return "Left";
            case 264: return "Down";
            case 265: return "Up";
            case 340:
            case 344: return "Shift";
            case 341:
            case 345: return "Ctrl";
            case 342:
            case 346: return "Alt";
            default: return key >= 290 && key <= 301 ? "F" + (key - 289) : "Key " + key;
        }
    }
}
