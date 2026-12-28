package caldoris.hearth.hiding;

import java.util.ArrayList;
import java.util.List;

public final class ProbeLog {
    private static int count;
    private static final List<String> KINDS = new ArrayList<>();

    private ProbeLog() {
    }

    public static synchronized void record(String kind) {
        count++;
        if (!KINDS.contains(kind) && KINDS.size() < 8) {
            KINDS.add(kind);
        }
    }

    public static synchronized void newConnection() {
        count = 0;
        KINDS.clear();
    }

    public static synchronized int count() {
        return count;
    }

    public static synchronized List<String> kinds() {
        return new ArrayList<>(KINDS);
    }
}
