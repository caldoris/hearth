package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import caldoris.hearth.social.SocialService.TranscriptLine;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TranscriptStore {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Type LINE_LIST_TYPE = new TypeToken<List<TranscriptLine>>() {}.getType();
    private static final int MAX_LINES_KEPT = 2000;

    public interface Sink {
        void changed(String key, TranscriptLine line);

        void removed(String key, String lineId);

        void clearedAll();
    }

    private volatile Sink sink;

    public void setSink(Sink sink) {
        this.sink = sink;
    }

    private final Path historyRoot;
    private UUID cacheOwner;
    private final Map<String, List<TranscriptLine>> cache = new LinkedHashMap<>();

    public TranscriptStore() {
        historyRoot = Platform.get().configDir().resolve("hearth").resolve("history");
        try {
            Files.createDirectories(historyRoot);
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't create chat history folder: " + e);
        }
    }

    private synchronized Path historyDir() {
        UUID me;
        try {
            me = caldoris.hearth.identity.PlayerIdentity.localUuid();
        } catch (RuntimeException e) {
            me = new UUID(0L, 0L);
        }
        if (!me.equals(cacheOwner)) {
            cache.clear();
            cacheOwner = me;
        }
        Path dir = historyRoot.resolve(me.toString());
        try {
            if (!Files.isDirectory(dir)) {
                Files.createDirectories(dir);
                Path marker = historyRoot.resolve(".moved-to-account-folders");
                if (!Files.exists(marker) && !me.equals(new UUID(0L, 0L))) {
                    try (java.util.stream.Stream<Path> old = Files.list(historyRoot)) {
                        for (Path file : (Iterable<Path>) old::iterator) {
                            if (Files.isRegularFile(file) && file.getFileName().toString().endsWith(".json")) {
                                Files.move(file, dir.resolve(file.getFileName()));
                            }
                        }
                    }
                    Compat.writeString(marker, "history files moved into per-account folders");
                }
            }
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't set up the chat history folder: " + e);
        }
        return dir;
    }

    public List<TranscriptLine> directHistory(UUID friendUuid) {
        return load(directKey(friendUuid));
    }

    public void appendDirect(UUID friendUuid, TranscriptLine line) {
        append(directKey(friendUuid), line);
    }

    public synchronized boolean editDirectLine(UUID friendUuid, String id, java.util.function.UnaryOperator<TranscriptLine> change) {
        if (id == null) {
            return false;
        }
        String key = directKey(friendUuid);
        List<TranscriptLine> lines = load(key);
        for (int i = 0; i < lines.size(); i++) {
            if (id.equals(lines.get(i).id())) {
                TranscriptLine changed = change.apply(lines.get(i));
                if (changed == lines.get(i)) {
                    return false;
                }
                lines.set(i, changed);
                save(key, lines);
                if (sink != null) {
                    sink.changed(key, changed);
                }
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeDirectLine(UUID friendUuid, String id, boolean wantOutgoing) {
        if (id == null) {
            return false;
        }
        String key = directKey(friendUuid);
        List<TranscriptLine> lines = load(key);
        for (int i = 0; i < lines.size(); i++) {
            if (id.equals(lines.get(i).id()) && lines.get(i).outgoing() == wantOutgoing) {
                lines.remove(i);
                save(key, lines);
                if (sink != null) {
                    sink.removed(key, id);
                }
                return true;
            }
        }
        return false;
    }

    public synchronized void removeDirectLinesFrom(UUID friendUuid, boolean outgoing) {
        String key = directKey(friendUuid);
        List<TranscriptLine> lines = load(key);
        List<TranscriptLine> gone = new ArrayList<>();
        for (TranscriptLine line : lines) {
            if (line.outgoing() == outgoing) {
                gone.add(line);
            }
        }
        if (lines.removeIf(line -> line.outgoing() == outgoing)) {
            save(key, lines);
            if (sink != null) {
                for (TranscriptLine line : gone) {
                    if (line.id() != null) {
                        sink.removed(key, line.id());
                    }
                }
            }
        }
    }

    public synchronized void clearAll() {
        clearAllLocal();
        if (sink != null) {
            sink.clearedAll();
        }
    }

    public synchronized void clearAllLocal() {
        cache.clear();
        try (java.util.stream.Stream<Path> files = Files.list(historyDir())) {
            files.forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private String directKey(UUID friendUuid) {
        return "dm-" + friendUuid;
    }

    private String partyKey(String partyId) {
        return "party-" + partyId;
    }

    private synchronized List<TranscriptLine> load(String key) {
        historyDir();
        return cache.computeIfAbsent(key, k -> {
            Path file = fileFor(k);
            if (!Files.exists(file)) {
                return new ArrayList<>();
            }
            try {
                String json = Compat.readString(file);
                List<TranscriptLine> lines = GSON.fromJson(json, LINE_LIST_TYPE);
                return lines != null ? new ArrayList<>(lines) : new ArrayList<>();
            } catch (Exception e) {
                System.err.println("[Hearth] Couldn't read chat history file " + file + ": " + e);
                return new ArrayList<>();
            }
        });
    }

    private synchronized void append(String key, TranscriptLine line) {
        List<TranscriptLine> lines = load(key);
        if (line.id() != null) {
            for (TranscriptLine existing : lines) {
                if (line.id().equals(existing.id())) {
                    return;
                }
            }
        }
        lines.add(line);
        while (lines.size() > MAX_LINES_KEPT) {
            lines.remove(0);
        }
        save(key, lines);
        if (sink != null) {
            sink.changed(key, line);
        }
    }

    public synchronized TranscriptLine findLine(String key, String id) {
        for (TranscriptLine line : load(key)) {
            if (id.equals(line.id())) {
                return line;
            }
        }
        return null;
    }

    public synchronized List<String> directKeys() {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        for (String key : cache.keySet()) {
            if (key.startsWith("dm-")) {
                keys.add(key);
            }
        }
        try (java.util.stream.Stream<Path> files = Files.list(historyDir())) {
            files.forEach(path -> {
                String name = path.getFileName().toString();
                if (name.startsWith("dm-") && name.endsWith(".json")) {
                    keys.add(name.substring(0, name.length() - 5));
                }
            });
        } catch (IOException ignored) {
        }
        return new ArrayList<>(keys);
    }

    public synchronized List<TranscriptLine> linesOf(String key) {
        return new ArrayList<>(load(key));
    }

    public synchronized boolean applyRemote(String key, TranscriptLine line) {
        List<TranscriptLine> lines = load(key);
        for (int i = 0; i < lines.size(); i++) {
            if (line.id().equals(lines.get(i).id())) {
                if (lines.get(i).equals(line)) {
                    return false;
                }
                lines.set(i, line);
                save(key, lines);
                return true;
            }
        }
        int at = lines.size();
        while (at > 0 && lines.get(at - 1).atMillis() > line.atMillis()) {
            at--;
        }
        lines.add(at, line);
        while (lines.size() > MAX_LINES_KEPT) {
            lines.remove(0);
        }
        save(key, lines);
        return true;
    }

    public synchronized boolean applyRemoteRemoval(String key, String id) {
        List<TranscriptLine> lines = load(key);
        for (int i = 0; i < lines.size(); i++) {
            if (id.equals(lines.get(i).id())) {
                lines.remove(i);
                save(key, lines);
                return true;
            }
        }
        return false;
    }

    private void save(String key, List<TranscriptLine> lines) {
        try {
            Compat.writeString(fileFor(key), GSON.toJson(lines));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save chat history: " + e);
        }
    }

    private Path fileFor(String key) {
        return historyDir().resolve(key + ".json");
    }
}
