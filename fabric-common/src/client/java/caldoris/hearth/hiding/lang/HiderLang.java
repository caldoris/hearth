package caldoris.hearth.hiding.lang;

import java.util.List;

public final class HiderLang {
    private HiderLang() {
    }

    public static void reload(List<String> filenames) {
    }

    public static String tr(String key, Object... args) {
        return switch (key) {
            case HiderStrings.ALERT_KEYRESOLUTION -> "A server tried to detect your mods with a key-resolution probe. It got the answer it would get without them.";
            default -> key;
        };
    }
}
