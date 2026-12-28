package caldoris.hearth.modtools;

import caldoris.hearth.hiding.HideReport;
import caldoris.hearth.platform.Platform;
import caldoris.hearth.social.ParentalControls;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ModHider {
    public static final String FORGE_ID = "forge";
    public static final String FORGE_NAME = "Minecraft Forge (mod loader)";

    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final Set<String> BUILT_IN = new HashSet<String>();

    static {
        BUILT_IN.add("minecraft");
        BUILT_IN.add("mcp");
        BUILT_IN.add("fml");
        BUILT_IN.add("forge");
        BUILT_IN.add("hearth");
    }

    public static final class Installed {
        private final String id;
        private final String name;

        public Installed(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public String id() { return id; }

        public String name() { return name; }
    }

    public static final class Rules {
        public final boolean active;
        public final boolean disguise;
        public final Set<String> channelIds;

        Rules(boolean active, boolean disguise, Set<String> channelIds) {
            this.active = active;
            this.disguise = disguise;
            this.channelIds = Collections.unmodifiableSet(channelIds);
        }
    }

    private static final class State {
        List<String> hidden = new ArrayList<String>();
        boolean vanilla;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ModHider INSTANCE = new ModHider();

    private State state = new State();
    private volatile Rules rules = new Rules(false, false, new HashSet<String>());
    private volatile HideReport lastReport;

    private ModHider() {
    }

    public static ModHider get() {
        return INSTANCE;
    }

    private Path stateFile() {
        return Platform.get().configDir().resolve("hearth").resolve("mod-hider.json");
    }

    public synchronized void register() {
        load();
        applyHiding();
    }

    public List<Installed> installedMods() {
        List<Installed> mods = new ArrayList<Installed>();
        for (ModContainer mod : Loader.instance().getActiveModList()) {
            String id = mod.getModId();
            if (id == null || BUILT_IN.contains(id.toLowerCase(Locale.ENGLISH))) {
                continue;
            }
            mods.add(new Installed(id, mod.getName() == null ? id : mod.getName()));
        }
        Collections.sort(mods, new Comparator<Installed>() {
            @Override
            public int compare(Installed a, Installed b) {
                return a.name().compareToIgnoreCase(b.name());
            }
        });
        mods.add(0, new Installed(FORGE_ID, FORGE_NAME));
        return mods;
    }

    public synchronized boolean isHidden(String modId) {
        return containsIgnoreCase(state.hidden, modId);
    }

    public synchronized void setHidden(String modId, boolean hide) {
        removeIgnoreCase(state.hidden, modId);
        if (hide) {
            state.hidden.add(modId);
        }
        save();
        applyHiding();
    }

    public synchronized boolean isLookVanilla() {
        return state.vanilla;
    }

    public synchronized void setLookVanilla(boolean vanilla) {
        state.vanilla = vanilla;
        save();
        applyHiding();
    }

    public synchronized void setAllHidden(boolean hide) {
        state.hidden.clear();
        if (hide) {
            for (Installed mod : installedMods()) {
                state.hidden.add(mod.id());
            }
        }
        save();
        applyHiding();
    }

    public synchronized List<String> hiddenNames() {
        List<String> names = new ArrayList<String>();
        if (!rules.active) {
            return names;
        }
        for (Installed mod : installedMods()) {
            if (state.vanilla || containsIgnoreCase(state.hidden, mod.id())) {
                names.add(mod.name());
            }
        }
        return names;
    }

    public synchronized void applyHiding() {
        boolean allowed = !ParentalControls.get().isLocked(ParentalControls.Control.NO_MOD_HIDING);
        Set<String> ids = new HashSet<String>();
        boolean disguise = false;
        if (allowed && state.vanilla) {
            disguise = true;
        } else if (allowed) {
            for (String id : state.hidden) {
                if (FORGE_ID.equalsIgnoreCase(id)) {
                    disguise = true;
                } else {
                    ids.add(id.toLowerCase(Locale.ENGLISH));
                }
            }
        }
        rules = new Rules(disguise || !ids.isEmpty(), disguise, ids);
    }

    public Rules rules() {
        return rules;
    }

    public boolean isActive() {
        return rules.active;
    }

    public void setReport(HideReport report) {
        lastReport = report;
    }

    public HideReport lastReport() {
        return lastReport;
    }

    private static boolean containsIgnoreCase(List<String> list, String value) {
        for (String entry : list) {
            if (entry.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private static void removeIgnoreCase(List<String> list, String value) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).equalsIgnoreCase(value)) {
                list.remove(i);
            }
        }
    }

    private void load() {
        try {
            Path file = stateFile();
            if (Files.exists(file)) {
                State loaded = GSON.fromJson(new String(Files.readAllBytes(file), UTF_8), State.class);
                if (loaded != null && loaded.hidden != null) {
                    state = loaded;
                }
            }
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't read the Mod Hider settings: " + e);
        } catch (RuntimeException e) {
            System.err.println("[Hearth] Couldn't read the Mod Hider settings: " + e);
        }
    }

    private void save() {
        try {
            Path file = stateFile();
            Files.createDirectories(file.getParent());
            Files.write(file, GSON.toJson(state).getBytes(UTF_8));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the Mod Hider settings: " + e);
        }
    }
}
