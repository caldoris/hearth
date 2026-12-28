package caldoris.hearth.modtools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import caldoris.hearth.HearthConstants;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.social.ParentalControls;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class ModHider {
    public record Installed(String id, String name) {
    }

    private static final class State {
        List<String> hidden = new ArrayList<>();
        boolean vanilla;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ModHider INSTANCE = new ModHider();

    private final Path stateFile = FabricLoader.getInstance().getConfigDir().resolve("hearth").resolve("mod-hider.json");
    private State state = new State();

    private ModHider() {
        load();
    }

    public static ModHider get() {
        return INSTANCE;
    }

    public void register() {
        applyHiding();
    }

    public List<Installed> installedMods() {
        List<Installed> mods = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (mod.getContainingMod().isPresent() || "builtin".equals(mod.getMetadata().getType())
                    || id.equals(HearthConstants.MOD_ID) || id.equals("minecraft") || id.equals("java")
                    || id.equals("fabricloader") || id.equals("fabric-api") || id.startsWith("fabric-")) {
                continue;
            }
            mods.add(new Installed(id, mod.getMetadata().getName()));
        }
        mods.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return mods;
    }

    public synchronized boolean isHidden(String modId) {
        return state.hidden.contains(modId);
    }

    public synchronized void setHidden(String modId, boolean hide) {
        if (hide && !state.hidden.contains(modId)) {
            state.hidden.add(modId);
        } else if (!hide) {
            state.hidden.remove(modId);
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
        List<String> names = new ArrayList<>();
        if (!HiderConfig.getInstance().isActive()) {
            return names;
        }
        if (state.vanilla) {
            for (Installed mod : installedMods()) {
                names.add(mod.name());
            }
            return names;
        }
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            if (state.hidden.contains(mod.getMetadata().getId())) {
                names.add(mod.getMetadata().getName());
            }
        }
        return names;
    }

    private static String hostId(ModContainer mod) {
        ModContainer current = mod;
        for (int i = 0; i < 10; i++) {
            Optional<ModContainer> parent = current.getContainingMod();
            if (parent.isEmpty()) {
                break;
            }
            current = parent.get();
        }
        return current.getMetadata().getId();
    }

    public synchronized void applyHiding() {
        boolean allowed = !ParentalControls.get().isLocked(ParentalControls.Control.NO_MOD_HIDING);
        Set<String> hide = new HashSet<>();
        Set<String> visible = new HashSet<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            boolean builtIn = id.equals("minecraft") || id.equals("java");
            boolean hidden = allowed && !builtIn
                    && (state.vanilla || state.hidden.contains(id) || state.hidden.contains(hostId(mod)));
            if (hidden) {
                hide.add(id);
            } else {
                visible.add(id);
            }
        }
        HiderConfig.getInstance().configure(!hide.isEmpty(), visible, hide, allowed && state.vanilla);
    }

    private void load() {
        try {
            if (Files.exists(stateFile)) {
                State loaded = GSON.fromJson(Files.readString(stateFile, StandardCharsets.UTF_8), State.class);
                if (loaded != null && loaded.hidden != null) {
                    state = loaded;
                }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't read the Mod Hider settings: " + e);
        }
    }

    private void save() {
        try {
            Files.createDirectories(stateFile.getParent());
            Files.writeString(stateFile, GSON.toJson(state), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the Mod Hider settings: " + e);
        }
    }
}
