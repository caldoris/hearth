package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import caldoris.hearth.backend.SocialBackend;
import caldoris.hearth.social.UserSettings.ProfanityLevel;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class ParentalControls {
    public enum Kind {
        PROFANITY,
        BLOCK
    }

    public enum Control {
        PROFANITY("profanity", "Profanity filter", Kind.PROFANITY),
        NO_OFFLINE("noOffline", "Going Offline", Kind.BLOCK),
        NO_DND("noDnd", "Do Not Disturb", Kind.BLOCK),
        NO_PURGE("noPurge", "Purge", Kind.BLOCK),
        NO_MOD_HIDING("noModHiding", "Mod Hider", Kind.BLOCK),
        NO_MUTING("noMuting", "Muting notifications", Kind.BLOCK),
        FRIEND_APPROVAL("friendApproval", "Friend requests", Kind.BLOCK),
        NO_HIDING_LAST_ONLINE("noHideLastOnline", "Hiding last online", Kind.BLOCK);

        private final String key;
        private final String label;
        private final Kind kind;

        Control(String key, String label, Kind kind) {
            this.key = key;
            this.label = label;
            this.kind = kind;
        }

        public String key() {
            return key;
        }

        public String label() {
            return label;
        }

        public Kind kind() {
            return kind;
        }

        public String[] options() {
            if (kind == Kind.BLOCK) {
                return new String[]{"blocked"};
            }
            ProfanityLevel[] levels = ProfanityLevel.values();
            String[] out = new String[levels.length];
            for (int i = 0; i < levels.length; i++) {
                out[i] = levels[i].name();
            }
            return out;
        }

        public String describe(String value) {
            if (value == null) {
                return "Unlocked";
            }
            if (kind == Kind.PROFANITY) {
                return "Locked to " + ProfanityLevel.valueOf(value).label();
            }
            return this == FRIEND_APPROVAL ? "Parent must approve" : "Blocked";
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type ENTRIES_TYPE = new TypeToken<Map<String, Map<String, String>>>() {}.getType();
    private static final ParentalControls INSTANCE = new ParentalControls();

    private final Path deviceFile = Compat.path(System.getProperty("user.home", "."), ".hearth", "device-controls.json");
    private final Map<String, Map<String, String>> deviceEntries = new LinkedHashMap<>();
    private volatile boolean admin;
    private volatile boolean known;
    private volatile java.util.Set<String> controllerParties = java.util.Collections.<String>emptySet();
    private volatile Map<String, String> accountLocks = Compat.mapOf();
    private volatile UUID account;

    private ParentalControls() {
        loadDevice();
    }

    public static ParentalControls get() {
        return INSTANCE;
    }

    public boolean isAdmin() {
        return admin;
    }

    public synchronized String controllingPartyId() {
        String own = accountLocks.get(SocialBackend.PARTY_KEY);
        if (own != null) {
            return own;
        }
        for (Map<String, String> entry : deviceEntries.values()) {
            String party = entry.get(SocialBackend.PARTY_KEY);
            if (party != null && !controllerParties.contains(party)) {
                return party;
            }
        }
        return null;
    }

    public synchronized String lockValue(Control control) {
        String result = admin ? null : accountLocks.get(control.key());
        for (Map.Entry<String, Map<String, String>> entry : deviceEntries.entrySet()) {
            if (controllerParties.contains(entry.getValue().get(SocialBackend.PARTY_KEY))) {
                continue;
            }
            String other = entry.getValue().get(control.key());
            if (other != null) {
                result = stricter(control, result, other);
            }
        }
        return result;
    }

    public boolean isLocked(Control control) {
        return lockValue(control) != null;
    }

    private static String stricter(Control control, String a, String b) {
        if (a == null) {
            return b;
        }
        if (b == null || a.equals(b)) {
            return a;
        }
        if (control.kind() == Kind.PROFANITY) {
            return ProfanityLevel.valueOf(a).ordinal() >= ProfanityLevel.valueOf(b).ordinal() ? a : b;
        }
        return a;
    }

    public boolean applyTo(UserSettings settings) {
        boolean changed = false;
        if (isLocked(Control.NO_MUTING)) {
            for (UserSettings.NotificationType type : UserSettings.NotificationType.values()) {
                if (!settings.notificationEnabled(type)) {
                    settings.setNotificationEnabled(type, true);
                    changed = true;
                }
                if (settings.volumeFor(type) <= 0.0F) {
                    settings.setVolume(type, 1.0F);
                    changed = true;
                }
            }
        }
        if (isLocked(Control.NO_MUTING)) {
            if (settings.masterVolume <= 0.0F) {
                settings.masterVolume = 1.0F;
                changed = true;
            }
            for (UserSettings.NotificationType type : UserSettings.NotificationType.values()) {
                if (!settings.soundOn(type) || settings.displayFor(type) == UserSettings.Display.NONE) {
                    settings.setSoundOn(type, true);
                    settings.setDisplay(type, UserSettings.Display.AUTO);
                    changed = true;
                }
            }
        }
        if (isLocked(Control.NO_MUTING)) {
            for (UserSettings.Style style : settings.personStyles.values()) {
                if (!style.notify || !style.soundOn || style.volume <= 0.0F || style.display == UserSettings.Display.NONE) {
                    style.notify = true;
                    style.soundOn = true;
                    style.volume = Math.max(style.volume, 1.0F);
                    style.display = style.display == UserSettings.Display.NONE ? UserSettings.Display.AUTO : style.display;
                    changed = true;
                }
            }
        }
        if (isLocked(Control.NO_HIDING_LAST_ONLINE) && !settings.showLastOnline) {
            settings.showLastOnline = true;
            changed = true;
        }
        String v = lockValue(Control.PROFANITY);
        if (v != null) {
            ProfanityLevel level = ProfanityLevel.valueOf(v);
            if (settings.profanity != level) {
                settings.profanity = level;
                changed = true;
            }
        }
        return changed;
    }

    public synchronized void update(UUID uuid, java.util.Set<String> controllingParties, Map<String, String> locks) {
        boolean isAdmin = !controllingParties.isEmpty();
        this.account = uuid;
        this.admin = isAdmin;
        this.controllerParties = Compat.setCopy(controllingParties);
        this.known = true;
        this.accountLocks = isAdmin ? Compat.mapOf() : java.util.Collections.unmodifiableMap(new java.util.HashMap<>(locks));
        if (isAdmin || locks.isEmpty()) {
            deviceEntries.remove(uuid.toString());
        } else {
            deviceEntries.put(uuid.toString(), new LinkedHashMap<>(locks));
        }
        saveDevice();
    }

    public void refreshOthers(SocialBackend backend) {
        UUID me = account;
        for (String key : new java.util.ArrayList<>(deviceEntries.keySet())) {
            if (me != null && key.equals(me.toString())) {
                continue;
            }
            try {
                UUID other = UUID.fromString(key);
                Map<String, String> current = backend.getParentalLocks(other);
                synchronized (this) {
                    if (current.isEmpty()) {
                        deviceEntries.remove(key);
                    } else {
                        deviceEntries.put(key, new LinkedHashMap<>(current));
                    }
                }
            } catch (Exception e) {
            }
        }
        saveDevice();
    }

    private void loadDevice() {
        try {
            if (Files.exists(deviceFile)) {
                Map<String, Map<String, String>> loaded = GSON.fromJson(Compat.readString(deviceFile), ENTRIES_TYPE);
                if (loaded != null) {
                    deviceEntries.putAll(loaded);
                }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't read the device controls: " + e);
        }
    }

    private synchronized void saveDevice() {
        try {
            Files.createDirectories(deviceFile.getParent());
            Compat.writeString(deviceFile, GSON.toJson(deviceEntries));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the device controls: " + e);
        }
    }
}
