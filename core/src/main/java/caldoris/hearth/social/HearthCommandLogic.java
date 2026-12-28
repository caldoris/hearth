package caldoris.hearth.social;

import caldoris.hearth.backend.SocialModels;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class HearthCommandLogic {
    private HearthCommandLogic() {
    }

    public static List<String> helpLines() {
        List<String> lines = new ArrayList<>();
        lines.add("\u00a73[Hearth]\u00a7r \u00a7eHearth commands:");
        lines.add("\u00a7b/hearth msg <player> [message] \u00a77- send a private message; with no message it locks your chat onto that player until you run it again");
        lines.add("\u00a7b/hearth reply <message> \u00a77- reply to whoever messaged you last");
        lines.add("\u00a7b/hearth guildchat [message] \u00a77- send to your guild and lock your chat to it; with no message it just toggles the lock");
        lines.add("\u00a7b/hearth groupchat <group> [message] \u00a77- the same for one of your group chats (put the name in quotes if it has spaces)");
        if (caldoris.hearth.platform.Platform.get().hasModHider()) lines.add("\u00a7b/hearth hider \u00a77- which mods you're hiding, and whether the server has tried to look at them");
        lines.add("\u00a7b/hearthdiag \u00a77- check Java, your login and the connection to Hearth's servers (use this if messages stop arriving)");
        lines.add("\u00a7b/hearth help \u00a77- show this list");
        return lines;
    }

    public static List<String> tokenize(String text) {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        boolean quoted = false;
        boolean any = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                quoted = !quoted;
                any = true;
            } else if (c == ' ' && !quoted) {
                if (any) {
                    words.add(word.toString());
                    word.setLength(0);
                    any = false;
                }
            } else {
                word.append(c);
                any = true;
            }
        }
        if (any) {
            words.add(word.toString());
        }
        return words;
    }

    public static void guildChat(String message) {
        if (message == null || message.trim().isEmpty()) {
            SocialService.get().togglePartyLock();
        } else {
            SocialService.get().lockToPartyAndSend(message);
        }
    }

    public static void reply(String message) {
        SocialService.get().replyToLastSender(message);
    }

    public static void msg(String player, String message) {
        if (message == null || message.trim().isEmpty()) {
            SocialService.get().toggleDirectLockByUsername(player);
        } else {
            SocialService.get().sendDirectByUsername(player, message);
        }
    }

    public static void groupChat(String wordsAfterSubcommand) {
        SocialService.get().groupChatCommand(tokenize(wordsAfterSubcommand));
    }

    public static void open(String kind, String arg) {
        if ("dm".equals(kind)) {
            try {
                UUID.fromString(arg);
            } catch (IllegalArgumentException e) {
                return;
            }
        }
        if ("screenshot".equals(kind)) {
            caldoris.hearth.platform.Platform.get().openHearth(kind, arg);
            return;
        }
        SocialService.get().openHearthChat(kind, arg);
    }

    public static List<String> friendNames() {
        List<String> names = new ArrayList<>();
        for (SocialModels.UserRecord friend : SocialService.get().friendsSnapshot()) {
            names.add(friend.username());
        }
        return names;
    }

    public static List<String> groupNames() {
        List<String> names = new ArrayList<>();
        for (String name : SocialService.get().groupNames()) {
            names.add(name.indexOf(' ') >= 0 ? "\"" + name + "\"" : name);
        }
        return names;
    }
}
