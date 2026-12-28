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

public final class ShotEditorSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ShotEditorSettings instance;

    public Map<String, Integer> keys = new LinkedHashMap<>();

    public boolean pickerSwitchesBack = true;
    public String viewerGroups = "Month";
    public boolean lineSnaps = true;
    public boolean invertZoom = false;

    public int[] palette = {0xFF000000, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    public int selectedSlot = 0;
    public int currentColor = 0xFF000000;

    public static final String[][] ACTIONS = {
            {"pen", "Pen"}, {"eraser", "Eraser"}, {"fill", "Fill bucket"}, {"pick", "Color picker"}, {"select", "Select"},
            {"line", "Line"}, {"box", "Box"}, {"circle", "Circle"}, {"text", "Text"}, {"crop", "Crop"}};

    private static Map<String, Integer> defaults() {
        Map<String, Integer> k = new LinkedHashMap<>();
        k.put("pen", 66);
        k.put("eraser", 69);
        k.put("fill", 71);
        k.put("pick", 73);
        k.put("select", 86);
        k.put("line", 76);
        k.put("box", 82);
        k.put("circle", 79);
        k.put("text", 84);
        k.put("crop", 67);
        return k;
    }

    private static Path file() {
        return Platform.get().configDir().resolve("hearth").resolve("screenshot-editor.json");
    }

    public static synchronized ShotEditorSettings get() {
        if (instance == null) {
            try {
                if (Files.exists(file())) {
                    instance = GSON.fromJson(Compat.readString(file()), ShotEditorSettings.class);
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[Hearth] Couldn't read the screenshot editor settings: " + e);
            }
            if (instance == null) {
                instance = new ShotEditorSettings();
            }
            if (instance.keys == null) {
                instance.keys = new LinkedHashMap<>();
            }
            if (instance.palette == null || instance.palette.length != 15) {
                instance.palette = new ShotEditorSettings().palette;
                instance.selectedSlot = 0;
                instance.currentColor = 0xFF000000;
            }
            instance.selectedSlot = Math.max(0, Math.min(14, instance.selectedSlot));
            for (Map.Entry<String, Integer> entry : defaults().entrySet()) {
                instance.keys.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        return instance;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Compat.writeString(file(), GSON.toJson(this));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the screenshot editor settings: " + e);
        }
    }
}
