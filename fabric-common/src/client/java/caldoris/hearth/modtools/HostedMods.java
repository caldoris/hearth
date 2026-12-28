package caldoris.hearth.modtools;

import caldoris.hearth.HearthConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModEnvironment;

import java.util.ArrayList;
import java.util.List;

public final class HostedMods {
    private HostedMods() {
    }

    public static List<String> entries() {
        List<String> entries = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (mod.getContainingMod().isPresent() || "builtin".equals(mod.getMetadata().getType())
                    || id.equals(HearthConstants.MOD_ID) || id.equals("minecraft") || id.equals("java")
                    || id.equals("fabricloader") || id.equals("fabric-api") || id.startsWith("fabric-")
                    || mod.getMetadata().getEnvironment() == ModEnvironment.CLIENT) {
                continue;
            }
            entries.add(id + "|" + mod.getMetadata().getName().replace('|', ' '));
        }
        return entries;
    }

    public static List<String> missing(List<String> hostEntries) {
        List<String> missing = new ArrayList<>();
        for (String entry : hostEntries) {
            int bar = entry.indexOf('|');
            String id = bar < 0 ? entry : entry.substring(0, bar);
            String name = bar < 0 ? entry : entry.substring(bar + 1);
            if (!FabricLoader.getInstance().isModLoaded(id)) {
                missing.add(name);
            }
        }
        return missing;
    }
}
