package caldoris.hearth.forge;

import caldoris.hearth.hiding.ChannelFilter;
import caldoris.hearth.hiding.HideReport;
import caldoris.hearth.modtools.ModHider;
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.social.ParentalControls;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class ForgeHiderReport {
    private ForgeHiderReport() {
    }

    static List<List<ChatPiece>> lines() {
        List<List<ChatPiece>> lines = new ArrayList<List<ChatPiece>>();
        ModHider hider = ModHider.get();
        String headline = "\u00a73[Hearth]\u00a7r \u00a7eMod Hider: \u00a7r";
        if (ParentalControls.get().isLocked(ParentalControls.Control.NO_MOD_HIDING)) {
            lines.add(one(headline + "\u00a77parental controls don't allow hiding mods."));
            return lines;
        }
        List<ModHider.Installed> hidden = new ArrayList<ModHider.Installed>();
        if (hider.isActive()) {
            for (ModHider.Installed mod : hider.installedMods()) {
                if (hider.isLookVanilla() || hider.isHidden(mod.id())) {
                    hidden.add(mod);
                }
            }
        }
        if (hidden.isEmpty()) {
            lines.add(one(headline + "\u00a77you aren't hiding any mods."));
            return lines;
        }
        HideReport report = hider.lastReport();
        lines.add(one(headline + "\u00a77hiding \u00a7f" + hidden.size() + "\u00a77 mod" + (hidden.size() == 1 ? "" : "s")
                + (hider.isLookVanilla() ? " (looking like vanilla)" : "") + "\u00a77. Hover a mod for details."));
        List<ChatPiece> names = new ArrayList<ChatPiece>();
        for (int i = 0; i < hidden.size(); i++) {
            ModHider.Installed mod = hidden.get(i);
            names.add(new ChatPiece("\u00a7f" + mod.name(), "\u00a7e" + mod.name() + "\n\u00a77" + whatWasDone(hider, report, mod), null));
            if (i < hidden.size() - 1) {
                names.add(ChatPiece.plain("\u00a77, "));
            }
        }
        lines.add(names);
        if (!caldoris.hearth.hiding.HookCheck.healthy()) {
            lines.add(Collections.singletonList(new ChatPiece("\u00a7cMod hiding isn't working. Hover for why.",
                    "\u00a77" + String.join("\n", caldoris.hearth.hiding.HookCheck.problems()), null)));
        }
        if (report == null || report.local()) {
            lines.add(one("\u00a77You haven't joined a server yet, so nothing has looked at your mods."));
        } else if (report.serverAskedForMods()) {
            lines.add(Collections.singletonList(new ChatPiece(
                    "\u00a7eThe server HAS asked for your mod list \u00a77(Forge's login handshake). Hover to see what it could read.",
                    whatTheServerRead(hider, report), null)));
        } else {
            lines.add(Collections.singletonList(new ChatPiece("\u00a7aThe server hasn't tried to look at your mods.",
                    "\u00a77It was only told your game's name (\u00a7f" + (report.brandAfter() == null ? "?" : report.brandAfter())
                            + "\u00a77) and the list of channels you listen on.", null)));
        }
        return lines;
    }

    private static List<ChatPiece> one(String text) {
        List<ChatPiece> list = new ArrayList<ChatPiece>();
        list.add(ChatPiece.plain(text));
        return list;
    }

    private static String whatWasDone(ModHider hider, HideReport report, ModHider.Installed mod) {
        if (mod.id().equals(ModHider.FORGE_ID) || hider.rules().disguise) {
            return "Nothing is announced to servers: your game calls itself vanilla and sends no channel list.";
        }
        if (report == null || report.local()) {
            return "Its network channels are left out of the list your game sends to servers (checked when you join one).";
        }
        List<String> removed = new ArrayList<String>();
        for (String channel : report.channelsRemoved()) {
            if (ChannelFilter.belongsTo(channel, mod.id())) {
                removed.add(channel);
            }
        }
        return "channels left out of the list sent to the last server: " + removed.size()
                + (removed.isEmpty() ? " (it announced none)" : " (" + String.join(", ", removed) + ")");
    }

    private static String whatTheServerRead(ModHider hider, HideReport report) {
        StringBuilder text = new StringBuilder("\u00a7eForge servers ask every Forge client for its full mod list while it logs in.\u00a77");
        text.append("\nHiding can't change what that handshake says.");
        if (hider.rules().disguise) {
            text.append("\n\n\u00a7aThe client name and channel list it saw said vanilla / nothing.");
        }
        List<String> all = new ArrayList<String>();
        for (ModHider.Installed mod : hider.installedMods()) {
            if (!mod.id().equals(ModHider.FORGE_ID)) {
                all.add(mod.name());
            }
        }
        int shown = Math.min(all.size(), 15);
        text.append("\n\n\u00a7cIt could see:\u00a77 ").append(all.isEmpty() ? "no other mods" : String.join(", ", all.subList(0, shown))
                + (all.size() > shown ? " and " + (all.size() - shown) + " more" : ""));
        return text.toString();
    }
}
