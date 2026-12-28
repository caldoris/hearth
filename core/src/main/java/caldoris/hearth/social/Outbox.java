package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import caldoris.hearth.identity.PlayerIdentity;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Outbox {
    public static final class Entry {
        private final String uuid;
        private final String name;
        private final String text;
        private final String chatId;
        private final long at;

        public Entry(String uuid, String name, String text, String chatId, long at) {
            this.uuid = uuid;
            this.name = name;
            this.text = text;
            this.chatId = chatId;
            this.at = at;
        }

        public String uuid() { return uuid; }

        public String name() { return name; }

        public String text() { return text; }

        public String chatId() { return chatId; }

        public long at() { return at; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Entry)) return false;
            Entry that = (Entry) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name) && java.util.Objects.equals(text, that.text) && java.util.Objects.equals(chatId, that.chatId) && at == that.at;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name, text, chatId, at });
        }

        @Override
        public String toString() {
            return "Entry[" + "uuid=" + uuid + ", " + "name=" + name + ", " + "text=" + text + ", " + "chatId=" + chatId + ", " + "at=" + at + "]";
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<Entry>>() {}.getType();

    private List<Entry> entries;

    private Path file() {
        return Platform.get().configDir().resolve("hearth")
                .resolve("outbox-" + PlayerIdentity.localUuid() + ".json");
    }

    private synchronized List<Entry> load() {
        if (entries == null) {
            entries = new ArrayList<>();
            try {
                if (Files.exists(file())) {
                    List<Entry> loaded = GSON.fromJson(Compat.readString(file()), LIST_TYPE);
                    if (loaded != null) {
                        entries.addAll(loaded);
                    }
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[Hearth] Couldn't read the outbox: " + e);
            }
        }
        return entries;
    }

    private synchronized void save() {
        try {
            Files.createDirectories(file().getParent());
            Compat.writeString(file(), GSON.toJson(load()));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the outbox: " + e);
        }
    }

    public synchronized void add(Entry entry) {
        load().add(entry);
        save();
    }

    public synchronized List<Entry> entries() {
        return new ArrayList<>(load());
    }

    public synchronized void remove(Entry entry) {
        load().remove(entry);
        save();
    }
}
