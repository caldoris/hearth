package caldoris.hearth.social;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class UserSettings {
    public enum ProfanityLevel {
        NONE("None"),
        MINIMUM("Minimum (slurs only)"),
        MAXIMUM("Maximum (swears and slurs)");

        private final String label;

        ProfanityLevel(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public ProfanityLevel next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public ProfanityLevel previous() {
            return values()[(ordinal() + values().length - 1) % values().length];
        }
    }

    public enum Audience {
        EVERYONE("Everyone"),
        FRIENDS_OF_FRIENDS("Friends of Friends"),
        PARTY_MEMBERS("Guild Members"),
        FRIENDS("Friends"),
        NOBODY("Nobody");

        public static final Audience[] FOR_FRIEND_REQUESTS = {EVERYONE, FRIENDS_OF_FRIENDS, PARTY_MEMBERS, NOBODY};
        public static final Audience[] FOR_MESSAGES_AND_INVITES = {EVERYONE, FRIENDS_OF_FRIENDS, PARTY_MEMBERS, FRIENDS, NOBODY};

        private final String label;

        Audience(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public Audience nextIn(Audience[] options) {
            for (int i = 0; i < options.length; i++) {
                if (options[i] == this) {
                    return options[(i + 1) % options.length];
                }
            }
            return options[0];
        }

        public Audience previousIn(Audience[] options) {
            for (int i = 0; i < options.length; i++) {
                if (options[i] == this) {
                    return options[(i + options.length - 1) % options.length];
                }
            }
            return options[options.length - 1];
        }

        public static Audience parse(String name, Audience fallback) {
            try {
                return valueOf(name);
            } catch (IllegalArgumentException | NullPointerException e) {
                return fallback;
            }
        }
    }

    public enum Sound {
        PLING("Pling", "block.note_block.pling"),
        BELL("Bell", "block.note_block.bell"),
        CHURCH_BELL("Church Bell", "block.bell.use"),
        CHIME("Chime", "block.note_block.chime"),
        HARP("Harp", "block.note_block.harp"),
        BIT("Bit", "block.note_block.bit"),
        DING("Ding", "entity.arrow.hit_player"),
        ANVIL("Anvil", "block.anvil.land"),
        LEVEL_UP("Level Up", "entity.player.levelup"),
        POP("Pop", "entity.item.pickup"),
        CLICK("Click", "ui.button.click"),
        FLUTE("Flute", "block.note_block.flute"),
        XYLOPHONE("Xylophone", "block.note_block.xylophone"),
        COW_BELL("Cow Bell", "block.note_block.cow_bell"),
        AMETHYST("Amethyst", "block.amethyst_block.hit"),
        TOAST("Swoosh", "ui.toast.in"),
        VILLAGER("Villager", "entity.villager.yes");

        private final String label;
        private final String path;

        Sound(String label, String path) {
            this.label = label;
            this.path = path;
        }

        public String label() {
            return label;
        }

        public String path() {
            return path;
        }

        public Sound next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public Sound previous() {
            return values()[(ordinal() + values().length - 1) % values().length];
        }

        public static Sound parse(String name, Sound fallback) {
            try {
                return valueOf(name);
            } catch (IllegalArgumentException | NullPointerException e) {
                return fallback;
            }
        }
    }

    public enum NotificationType {
        DIRECT_MESSAGE("Direct messages", Sound.DING),
        PARTY_MESSAGE("Guild chat", Sound.DING),
        GROUP_MESSAGE("Group chats", Sound.DING),
        FRIEND_REQUEST("Friend requests", Sound.BELL),
        FRIEND_ACCEPTED("Request accepted", Sound.BELL),
        PARTY_INVITE("Guild invites", Sound.HARP),
        GAME_INVITE("Game invites", Sound.PLING),
        FRIEND_ONLINE("Friend online", Sound.POP),
        PARTY_MEMBER_JOINED("Member joined", Sound.HARP),
        PARTY_MEMBER_LEFT("Member left", Sound.HARP),
        PARTY_SETTINGS_CHANGED("Guild changes", Sound.HARP),
        PARENT_APPROVAL("Approvals (parents)", Sound.CHIME);

        private final String label;
        private final Sound defaultSound;

        NotificationType(String label, Sound defaultSound) {
            this.label = label;
            this.defaultSound = defaultSound;
        }

        public String label() {
            return label;
        }

        public Sound defaultSound() {
            return defaultSound;
        }
    }

    public enum Display {
        AUTO("Automatic"), POPUP("Popup"), CHAT("Chat line"), BOTH("Popup and chat"), NONE("Sound only");

        private final String label;

        Display(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public volatile float masterVolume = 1.0F;
    private final Map<NotificationType, Display> displays = new ConcurrentHashMap<>();
    private final java.util.Set<NotificationType> silent = ConcurrentHashMap.newKeySet();
    private final java.util.Set<NotificationType> throughDnd = ConcurrentHashMap.newKeySet();

    public Display displayFor(NotificationType type) {
        return displays.getOrDefault(type, Display.AUTO);
    }

    public void setDisplay(NotificationType type, Display display) {
        displays.put(type, display);
    }

    public boolean soundOn(NotificationType type) {
        return !silent.contains(type);
    }

    public void setSoundOn(NotificationType type, boolean on) {
        if (on) {
            silent.remove(type);
        } else {
            silent.add(type);
        }
    }

    public boolean throughDnd(NotificationType type) {
        return throughDnd.contains(type);
    }

    public void setThroughDnd(NotificationType type, boolean through) {
        if (through) {
            throughDnd.add(type);
        } else {
            throughDnd.remove(type);
        }
    }

    public void copyToAll(NotificationType from) {
        for (NotificationType type : NotificationType.values()) {
            setDisplay(type, displayFor(from));
            setSoundOn(type, soundOn(from));
            setSound(type, soundFor(from));
            setPitch(type, pitchFor(from));
            setVolume(type, volumeFor(from));
        }
    }
    public final java.util.Set<String> mutedChats = new java.util.concurrent.CopyOnWriteArraySet<>();
    public volatile boolean allowJoinWithoutInvite = true;
    public volatile boolean showLastOnline = true;
    public volatile boolean discordChatStyle = false;
    public volatile ProfanityLevel profanity = ProfanityLevel.MINIMUM;
    public volatile Audience friendRequests = Audience.EVERYONE;
    public volatile Audience messages = Audience.EVERYONE;
    public volatile Audience partyInvites = Audience.FRIENDS;
    public volatile Audience gameInvites = Audience.FRIENDS;

    private final Map<NotificationType, Boolean> notificationsEnabled = new ConcurrentHashMap<>();
    private final Map<NotificationType, Sound> sounds = new ConcurrentHashMap<>();
    private final Map<UUID, Sound> friendSounds = new ConcurrentHashMap<>();
    public final java.util.List<String> chatTabs = new java.util.concurrent.CopyOnWriteArrayList<>();
    public volatile boolean firstFriendTabDone;
    private final Map<NotificationType, Float> pitches = new ConcurrentHashMap<>();
    private final Map<NotificationType, Float> volumes = new ConcurrentHashMap<>();

    public boolean notificationEnabled(NotificationType type) {
        return notificationsEnabled.getOrDefault(type, true);
    }

    public void setNotificationEnabled(NotificationType type, boolean enabled) {
        notificationsEnabled.put(type, enabled);
    }

    public Sound soundFor(NotificationType type) {
        return sounds.getOrDefault(type, type.defaultSound());
    }

    public void setSound(NotificationType type, Sound sound) {
        sounds.put(type, sound);
    }

    public float pitchFor(NotificationType type) {
        return pitches.getOrDefault(type, 1.0F);
    }

    public void setPitch(NotificationType type, float pitch) {
        pitches.put(type, Math.round(Math.max(0.5F, Math.min(2.0F, pitch)) * 20.0F) / 20.0F);
    }

    public float volumeFor(NotificationType type) {
        return volumes.getOrDefault(type, 1.0F);
    }

    public void setVolume(NotificationType type, float volume) {
        volumes.put(type, Math.round(Math.max(0.0F, Math.min(2.0F, volume)) * 20.0F) / 20.0F);
    }

    public Sound friendSound(UUID friend) {
        return friendSounds.get(friend);
    }

    public void setFriendSound(UUID friend, Sound sound) {
        if (sound == null) {
            friendSounds.remove(friend);
        } else {
            friendSounds.put(friend, sound);
        }
    }

    public static final class Style {
        public volatile boolean notify = true;
        public volatile Display display = Display.AUTO;
        public volatile boolean soundOn = true;
        public volatile Sound sound = Sound.DING;
        public volatile float pitch = 1.0F;
        public volatile float volume = 1.0F;
        public volatile boolean throughDnd;
    }

    public static final NotificationType[] PER_PERSON = {NotificationType.DIRECT_MESSAGE, NotificationType.GROUP_MESSAGE,
            NotificationType.PARTY_MESSAGE, NotificationType.FRIEND_ONLINE, NotificationType.GAME_INVITE,
            NotificationType.PARTY_INVITE, NotificationType.FRIEND_REQUEST, NotificationType.FRIEND_ACCEPTED};

    public final Map<String, Style> personStyles = new ConcurrentHashMap<>();

    public Style personStyle(UUID person, NotificationType type) {
        return person == null ? null : personStyles.get(person + ":" + type.name());
    }

    public Style styleFor(NotificationType type, UUID from) {
        Style own = personStyle(from, type);
        if (own != null) {
            return own;
        }
        Style style = new Style();
        style.notify = notificationEnabled(type);
        style.display = displayFor(type);
        style.soundOn = soundOn(type);
        Sound friend = type == NotificationType.DIRECT_MESSAGE && from != null ? friendSound(from) : null;
        style.sound = friend != null ? friend : soundFor(type);
        style.pitch = pitchFor(type);
        style.volume = volumeFor(type);
        style.throughDnd = throughDnd(type);
        return style;
    }

    public void setPersonCustom(UUID person, NotificationType type, boolean custom) {
        if (custom) {
            personStyles.put(person + ":" + type.name(), styleFor(type, person));
        } else {
            personStyles.remove(person + ":" + type.name());
            if (type == NotificationType.DIRECT_MESSAGE) {
                friendSounds.remove(person);
            }
        }
    }

    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("allowJoinWithoutInvite", allowJoinWithoutInvite);
        root.addProperty("showLastOnline", showLastOnline);
        root.addProperty("profanity", profanity.name());
        root.addProperty("friendRequests", friendRequests.name());
        root.addProperty("messages", messages.name());
        root.addProperty("partyInvites", partyInvites.name());
        root.addProperty("gameInvites", gameInvites.name());
        JsonObject enabled = new JsonObject();
        notificationsEnabled.forEach((type, value) -> enabled.addProperty(type.name(), value));
        root.add("notifications", enabled);
        JsonObject soundMap = new JsonObject();
        sounds.forEach((type, value) -> soundMap.addProperty(type.name(), value.name()));
        root.add("sounds", soundMap);
        JsonObject friendMap = new JsonObject();
        friendSounds.forEach((uuid, value) -> friendMap.addProperty(uuid.toString(), value.name()));
        root.add("friendSounds", friendMap);
        com.google.gson.JsonArray tabs = new com.google.gson.JsonArray();
        for (String tab : chatTabs) {
            tabs.add(new com.google.gson.JsonPrimitive(tab));
        }
        root.add("chatTabs", tabs);
        root.addProperty("firstFriendTabDone", firstFriendTabDone);
        com.google.gson.JsonArray muted = new com.google.gson.JsonArray();
        for (String chat : mutedChats) {
            muted.add(new com.google.gson.JsonPrimitive(chat));
        }
        root.add("mutedChats", muted);
        JsonObject pitchMap = new JsonObject();
        pitches.forEach((type, value) -> pitchMap.addProperty(type.name(), value));
        root.add("pitches", pitchMap);
        JsonObject volumeMap = new JsonObject();
        volumes.forEach((type, value) -> volumeMap.addProperty(type.name(), value));
        root.add("volumes", volumeMap);
        root.addProperty("masterVolume", masterVolume);
        JsonObject how = new JsonObject();
        for (NotificationType type : NotificationType.values()) {
            JsonObject one = new JsonObject();
            one.addProperty("display", displayFor(type).name());
            one.addProperty("silent", !soundOn(type));
            one.addProperty("dnd", throughDnd(type));
            how.add(type.name(), one);
        }
        root.add("delivery", how);
        JsonObject people = new JsonObject();
        personStyles.forEach((key, style) -> {
            JsonObject one = new JsonObject();
            one.addProperty("notify", style.notify);
            one.addProperty("display", style.display.name());
            one.addProperty("soundOn", style.soundOn);
            one.addProperty("sound", style.sound.name());
            one.addProperty("pitch", style.pitch);
            one.addProperty("volume", style.volume);
            one.addProperty("dnd", style.throughDnd);
            people.add(key, one);
        });
        root.add("people", people);
        return root.toString();
    }

    public static UserSettings fromJson(String json) {
        UserSettings settings = new UserSettings();
        if (json == null || Compat.isBlank(json)) {
            return settings;
        }
        try {
            JsonObject root = Json.parse(json).getAsJsonObject();
            if (root.has("showLastOnline")) {
                settings.showLastOnline = root.get("showLastOnline").getAsBoolean();
            }
            if (root.has("allowJoinWithoutInvite")) {
                settings.allowJoinWithoutInvite = root.get("allowJoinWithoutInvite").getAsBoolean();
            }
            if (root.has("profanity")) {
                try {
                    settings.profanity = ProfanityLevel.valueOf(root.get("profanity").getAsString());
                } catch (IllegalArgumentException ignored) {
                }
            }
            settings.friendRequests = Audience.parse(string(root, "friendRequests"), settings.friendRequests);
            settings.messages = Audience.parse(string(root, "messages"), settings.messages);
            settings.partyInvites = Audience.parse(string(root, "partyInvites"), settings.partyInvites);
            settings.gameInvites = Audience.parse(string(root, "gameInvites"), settings.gameInvites);
            if (root.has("notifications")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("notifications").entrySet()) {
                    try {
                        settings.notificationsEnabled.put(NotificationType.valueOf(entry.getKey()), entry.getValue().getAsBoolean());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            if (root.has("sounds")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("sounds").entrySet()) {
                    try {
                        settings.sounds.put(NotificationType.valueOf(entry.getKey()), Sound.valueOf(entry.getValue().getAsString()));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            if (root.has("friendSounds")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("friendSounds").entrySet()) {
                    try {
                        settings.friendSounds.put(UUID.fromString(entry.getKey()), Sound.valueOf(entry.getValue().getAsString()));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            if (root.has("chatTabs") && root.get("chatTabs").isJsonArray()) {
                for (JsonElement tab : root.getAsJsonArray("chatTabs")) {
                    settings.chatTabs.add(tab.getAsString());
                }
            }
            if (root.has("mutedChats") && root.get("mutedChats").isJsonArray()) {
                for (JsonElement chat : root.getAsJsonArray("mutedChats")) {
                    settings.mutedChats.add(chat.getAsString());
                }
            }
            if (root.has("firstFriendTabDone")) {
                settings.firstFriendTabDone = root.get("firstFriendTabDone").getAsBoolean();
            }
            if (root.has("masterVolume")) {
                settings.masterVolume = Math.max(0.0F, Math.min(2.0F, root.get("masterVolume").getAsFloat()));
            }
            if (root.has("delivery")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("delivery").entrySet()) {
                    try {
                        NotificationType type = NotificationType.valueOf(entry.getKey());
                        JsonObject one = entry.getValue().getAsJsonObject();
                        settings.setDisplay(type, Display.valueOf(one.get("display").getAsString()));
                        settings.setSoundOn(type, !one.get("silent").getAsBoolean());
                        settings.setThroughDnd(type, one.get("dnd").getAsBoolean());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            if (root.has("people")) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("people").entrySet()) {
                    JsonObject one = entry.getValue().getAsJsonObject();
                    Style style = new Style();
                    style.notify = one.get("notify").getAsBoolean();
                    style.soundOn = one.get("soundOn").getAsBoolean();
                    style.pitch = one.get("pitch").getAsFloat();
                    style.volume = one.get("volume").getAsFloat();
                    style.throughDnd = one.get("dnd").getAsBoolean();
                    try {
                        style.display = Display.valueOf(one.get("display").getAsString());
                        style.sound = Sound.valueOf(one.get("sound").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                    settings.personStyles.put(entry.getKey(), style);
                }
            }
            readFloats(root, "pitches", settings.pitches);
            readFloats(root, "volumes", settings.volumes);
        } catch (RuntimeException e) {
            return new UserSettings();
        }
        return settings;
    }

    private static void readFloats(JsonObject root, String key, Map<NotificationType, Float> into) {
        if (!root.has(key)) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject(key).entrySet()) {
            try {
                into.put(NotificationType.valueOf(entry.getKey()), entry.getValue().getAsFloat());
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private static String string(JsonObject root, String key) {
        return root.has(key) ? root.get(key).getAsString() : null;
    }
}
