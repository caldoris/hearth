package caldoris.hearth.client;

import caldoris.hearth.HearthConstants;
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class ScreenshotWatcher {
    private static final Pattern TAKEN_BY_GAME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}_\\d{2}\\.\\d{2}\\.\\d{2}(_\\d+)?\\.png");
    private static final Set<String> known = new HashSet<>();
    private static final Map<Path, Long> writing = new HashMap<>();
    private static boolean started;
    private static long lastChange = -1;
    private static int ticks;

    private ScreenshotWatcher() {
    }

    public static void tick() {
        if (++ticks % 4 != 0) {
            return;
        }
        Path dir = ImageTools.screenshotsDir();
        try {
            if (!Files.isDirectory(dir)) {
                started = true;
                return;
            }
            long changed = Files.getLastModifiedTime(dir).toMillis();
            if (changed != lastChange) {
                lastChange = changed;
                try (Stream<Path> files = Files.list(dir)) {
                    files.forEach(file -> {
                        String name = file.getFileName().toString();
                        if (known.add(name) && started && TAKEN_BY_GAME.matcher(name).matches()) {
                            writing.put(file, -1L);
                        }
                    });
                }
                started = true;
            }
            for (Path file : new ArrayList<>(writing.keySet())) {
                long size = Files.exists(file) ? Files.size(file) : -1;
                if (size > 0 && size == writing.get(file)) {
                    writing.remove(file);
                    announce(file);
                } else if (size < 0) {
                    writing.remove(file);
                } else {
                    writing.put(file, size);
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private static void announce(Path file) {
        List<ChatPiece> line = new ArrayList<>();
        line.add(ChatPiece.plain(HearthConstants.CHAT_PREFIX + "Screenshot copied to your clipboard. "));
        line.add(new ChatPiece("\u00a7b\u00a7nEdit it", "Open this screenshot in the editor",
                "/hearth open screenshot " + file.getFileName()));
        Platform.get().chatPieces(line);
        ImageTools.copyImage(file, result -> {
            if (!result.startsWith("Copied")) {
                Platform.get().chatLine(HearthConstants.CHAT_PREFIX + result);
            }
        });
    }
}
