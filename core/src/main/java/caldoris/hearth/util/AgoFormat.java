package caldoris.hearth.util;

public final class AgoFormat {
    private AgoFormat() {
    }

    public static String ago(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        if (seconds < 60) {
            return "just now";
        }
        double minutes = seconds / 60.0;
        if (minutes < 59.5) {
            return Math.round(minutes) + "m ago";
        }
        double hours = seconds / 3600.0;
        if (hours < 23.5) {
            return Math.round(hours) + "h ago";
        }
        double days = seconds / 86400.0;
        if (days < 6.5) {
            return Math.round(days) + "d ago";
        }
        if (days < 30) {
            return Math.round(days / 7.0) + "w ago";
        }
        if (days < 345) {
            return Math.round(days / 30.44) + "mo ago";
        }
        return Math.max(1L, Math.round(days / 365.25)) + "y ago";
    }
}
