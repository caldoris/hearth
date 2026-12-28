package caldoris.hearth.hiding;

import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.tracking.ModRegistry;
import caldoris.hearth.modtools.ModHider;
import caldoris.hearth.platform.ChatPiece;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class HidingDiagnostics {
    private HidingDiagnostics() {
    }

    public static List<List<ChatPiece>> hiderLines() {
        List<List<ChatPiece>> lines = new ArrayList<>();
        HiderConfig config = HiderConfig.getInstance();
        ModHider hider = ModHider.get();
        List<ModHider.Installed> hidden = new ArrayList<>();
        if (config.isActive()) {
            for (ModHider.Installed mod : hider.installedMods()) {
                if (hider.isLookVanilla() || hider.isHidden(mod.id())) {
                    hidden.add(mod);
                }
            }
        }
        String headline = "\u00a73[Hearth]\u00a7r \u00a7eMod Hider: \u00a7r";
        if (hidden.isEmpty()) {
            lines.add(pieces(headline + "\u00a77you aren't hiding any mods."));
            return lines;
        }
        lines.add(pieces(headline + "\u00a77hiding \u00a7f" + hidden.size() + "\u00a77 mod" + (hidden.size() == 1 ? "" : "s")
                + (hider.isLookVanilla() ? " (looking like vanilla)" : "") + "\u00a77. Hover a mod for details."));
        List<ChatPiece> names = new ArrayList<>();
        for (int i = 0; i < hidden.size(); i++) {
            ModHider.Installed mod = hidden.get(i);
            names.add(new ChatPiece("\u00a7f" + mod.name(), "\u00a7e" + mod.name() + "\n\u00a77" + stats(mod.id()), null));
            if (i < hidden.size() - 1) {
                names.add(ChatPiece.plain("\u00a77, "));
            }
        }
        lines.add(names);
        if (!HookCheck.healthy()) {
            lines.add(java.util.Collections.singletonList(new ChatPiece("\u00a7cThe Mod Hider may not be working. Hover for why.",
                    "\u00a77" + String.join("\n", HookCheck.problems()), null)));
        }
        int tries = ProbeLog.count();
        if (tries == 0) {
            lines.add(pieces("\u00a7aThe server hasn't tried to look at your mods."));
        } else {
            lines.add(java.util.Collections.singletonList(new ChatPiece(
                    "\u00a7eThe server HAS tried to look at your mods \u00a77(" + tries + (tries == 1 ? " time" : " times") + "). Hover to see what it could read.",
                    whatTheServerCouldRead(hidden), null)));
        }
        return lines;
    }

    private static List<ChatPiece> pieces(String text) {
        List<ChatPiece> list = new ArrayList<>();
        list.add(ChatPiece.plain(text));
        return list;
    }

    private static String whatTheServerCouldRead(List<ModHider.Installed> hidden) {
        StringBuilder text = new StringBuilder("\u00a7eWhat the server tried:\u00a77");
        for (String kind : ProbeLog.kinds()) {
            text.append("\n- ").append(kind);
        }
        HiderConfig config = HiderConfig.getInstance();
        if (config.getSettings().isVanillaMode()) {
            text.append("\n\n\u00a7aIt saw you as a vanilla client: no mods and no mod channels.");
            return text.toString();
        }
        List<String> hiddenNames = new ArrayList<>();
        for (ModHider.Installed mod : hidden) {
            hiddenNames.add(mod.name());
        }
        List<String> seen = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (mod.getContainingMod().isPresent() || "builtin".equals(mod.getMetadata().getType()) || id.equals("minecraft") || id.equals("java")) {
                continue;
            }
            if (!ModHider.get().isHidden(id) && !hiddenNames.contains(mod.getMetadata().getName())) {
                seen.add(mod.getMetadata().getName());
            }
        }
        text.append("\n\n\u00a7aIt could NOT see:\u00a77 ").append(list(hiddenNames));
        text.append("\n\u00a7cIt could see:\u00a77 ").append(seen.isEmpty() ? "no mods" : list(seen));
        return text.toString();
    }

    private static String list(List<String> names) {
        int shown = Math.min(names.size(), 15);
        String joined = String.join(", ", names.subList(0, shown));
        return names.size() > shown ? joined + " and " + (names.size() - shown) + " more" : joined;
    }

    private static String stats(String id) {
        ModRegistry.ModInfo info = ModRegistry.getModInfo(id);
        if (info == null) {
            return "Nothing was recorded for this mod, so it can't be told apart from the game yet.";
        }
        int channelLeaks = 0;
        for (Object channel : info.getChannels()) {
            if (channel instanceof Identifier identifier && ModRegistry.isWhitelistedChannel(identifier)) {
                channelLeaks++;
            }
        }
        int keyLeaks = 0;
        for (String key : info.getTranslationKeys()) {
            if (ModRegistry.isWhitelistedTranslationKey(key)) {
                keyLeaks++;
            }
        }
        int bindLeaks = 0;
        for (String bind : info.getKeybinds()) {
            if (ModRegistry.isWhitelistedKeybind(bind)) {
                bindLeaks++;
            }
        }
        return "keys " + info.getTranslationKeys().size() + " (" + keyLeaks + " visible), keybinds " + info.getKeybinds().size()
                + " (" + bindLeaks + " visible), channels " + info.getChannels().size() + " (" + channelLeaks + " visible)"
                + (ModRegistry.aggregateContent(id).isEmpty() ? "\n\u00a7cNothing recorded: this mod can't be told apart yet." : "");
    }
}
