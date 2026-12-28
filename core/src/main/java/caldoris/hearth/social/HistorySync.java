package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import caldoris.hearth.backend.SocialBackend;
import caldoris.hearth.social.SocialService.TranscriptLine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class HistorySync implements TranscriptStore.Sink {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long CYCLE_SECONDS = 300L;
    private static final long OVERLAP_MILLIS = 120_000L;

    private static final class State {
        long cursor;
        boolean initialUploadDone;
        int textSyncVersion;
        long clearedApplied;
        boolean clearPending;
        List<String> dirty = new ArrayList<>();
    }

    private final SocialBackend backend;
    private final TranscriptStore store;
    private Path stateFilePath;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "hearth-history-sync");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<String> dirty = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean pullQueued = new AtomicBoolean(false);
    private final AtomicBoolean flushQueued = new AtomicBoolean(false);
    private volatile State state = new State();
    private volatile boolean started;

    public HistorySync(SocialBackend backend, TranscriptStore store) {
        this.backend = backend;
        this.store = store;
        store.setSink(this);
    }

    public void start() {
        synchronized (stateLock) {
            if (started) {
                return;
            }
            started = true;
        }
        startNow();
    }

    private void startNow() {
        loadState();
        dirty.addAll(state.dirty);
        worker.scheduleWithFixedDelay(this::cycle, 15, CYCLE_SECONDS, TimeUnit.SECONDS);
    }

    public void pullSoon() {
        if (started && pullQueued.compareAndSet(false, true)) {
            long wait = Math.max(0L, lastPullRequestMillis + 4_000 - System.currentTimeMillis());
            worker.schedule(() -> {
                pullQueued.set(false);
                lastPullRequestMillis = System.currentTimeMillis();
                cycle();
            }, wait, TimeUnit.MILLISECONDS);
        }
    }

    private volatile long lastPullRequestMillis;

    private void cycle() {
        try {
            if (!state.initialUploadDone || state.textSyncVersion < 2) {
                state.cursor = 0L;
                pull();
                for (String key : store.directKeys()) {
                    for (TranscriptLine line : store.linesOf(key)) {
                        if (line.id() != null) {
                            dirty.add(key + "\n" + line.id());
                        }
                    }
                }
                state.initialUploadDone = true;
                state.textSyncVersion = 2;
                saveState();
            }
            flush();
            pull();
        } catch (Exception e) {
        }
    }

    @Override
    public void changed(String key, TranscriptLine line) {
        if (key.startsWith("dm-") && line.id() != null) {
            dirty.add(key + "\n" + line.id());
            scheduleFlush();
        }
    }

    @Override
    public void removed(String key, String lineId) {
        if (key.startsWith("dm-") && lineId != null) {
            dirty.add(key + "\n" + lineId);
            scheduleFlush();
        }
    }

    @Override
    public void clearedAll() {
        state.clearPending = true;
        dirty.clear();
        saveState();
        scheduleFlush();
    }

    private void scheduleFlush() {
        if (started && flushQueued.compareAndSet(false, true)) {
            worker.schedule(() -> {
                flushQueued.set(false);
                try {
                    flush();
                } catch (Exception e) {
                }
            }, 2, TimeUnit.SECONDS);
        }
    }

    private void flush() throws IOException, InterruptedException {
        if (state.clearPending) {
            backend.archiveDeleteEverything();
            backend.archivePutClearNote();
            state.clearedApplied = System.currentTimeMillis();
            state.clearPending = false;
            saveState();
        }
        List<String> todo = new ArrayList<>(dirty);
        try {
            for (String entry : todo) {
                int split = entry.indexOf('\n');
                String conv = entry.substring(0, split);
                String lineId = entry.substring(split + 1);
                TranscriptLine line = store.findLine(conv, lineId);
                if (line != null) {
                    backend.archivePutLine(conv, lineId, GSON.toJson(line));
                } else {
                    backend.archiveRemoveLine(conv, lineId);
                }
                dirty.remove(entry);
            }
        } finally {
            state.dirty = new ArrayList<>(dirty);
            saveState();
        }
        if (!todo.isEmpty()) {
            backend.signals().bump(caldoris.hearth.identity.PlayerIdentity.localUuid(), "archive");
        }
    }

    private void pull() throws IOException, InterruptedException {
        List<SocialBackend.ArchivedLine> saved = backend.archiveFetchSince(Math.max(-1L, state.cursor - OVERLAP_MILLIS));
        long newest = state.cursor;
        for (SocialBackend.ArchivedLine item : saved) {
            newest = Math.max(newest, item.updatedAt());
            if ("*".equals(item.conv())) {
                if (item.updatedAt() > state.clearedApplied) {
                    store.clearAllLocal();
                    ChatImageStore.clearAll();
                    state.clearedApplied = item.updatedAt();
                }
                continue;
            }
            if (item.conv() == null || !item.conv().startsWith("dm-") || item.lineId() == null) {
                continue;
            }
            if (dirty.contains(item.conv() + "\n" + item.lineId())) {
                continue;
            }
            if (item.deleted()) {
                store.applyRemoteRemoval(item.conv(), item.lineId());
                continue;
            }
            try {
                TranscriptLine line = GSON.fromJson(item.json(), TranscriptLine.class);
                if (line == null || line.id() == null) {
                    continue;
                }
                store.applyRemote(item.conv(), line);
            } catch (RuntimeException e) {
            }
        }
        state.cursor = newest;
        saveState();
    }

    private Path stateFile() {
        if (stateFilePath == null) {
            String account;
            try {
                account = caldoris.hearth.identity.PlayerIdentity.localUuid().toString();
            } catch (RuntimeException e) {
                account = "unknown";
            }
            Path dir = Platform.get().configDir().resolve("hearth");
            stateFilePath = dir.resolve("history-sync-" + account + ".json");
        }
        return stateFilePath;
    }

    private void loadState() {
        try {
            if (Files.exists(stateFile())) {
                State loaded = GSON.fromJson(Compat.readString(stateFile()), State.class);
                if (loaded != null) {
                    if (loaded.dirty == null) {
                        loaded.dirty = new ArrayList<>();
                    }
                    state = loaded;
                }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't read the history sync state: " + e);
        }
    }

    private final Object stateLock = new Object();

    private void saveState() {
        synchronized (stateLock) {
        try {
            Files.createDirectories(stateFile().getParent());
            Compat.writeString(stateFile(), GSON.toJson(state));
        } catch (IOException e) {
            System.err.println("[Hearth] Couldn't save the history sync state: " + e);
        }
        }
    }
}
