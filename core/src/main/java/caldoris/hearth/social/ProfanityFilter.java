package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.social.UserSettings.ProfanityLevel;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ProfanityFilter {
    private static final String[] SLURS_ROT13 = {"avttre", "avttn", "fnaqavttre", "snttbg", "snt", "qlxr", "genaal", "ergneq", "xvxr", "puvax", "tbbx", "fcvp", "jrgonpx", "ornare", "cnxv", "gbjryurnq", "enturnq", "pbba"};
    private static final String[] SWEARS_ROT13 = {"shpx", "zbgureshpx", "fuvg", "ohyyfuvg", "fuvgurnq", "ovgpu", "onfgneq", "nffubyr", "nff", "nefr", "nefrubyr", "qvpx", "qvpxurnq", "pbpx", "phag", "chffl", "juber", "fyhg", "gjng", "jnaxre", "obyybpxf", "cevpx", "cvff", "penc", "qnza", "tbqqnza", "qbhpur", "qbhpuront", "wnpxnff", "qhzonff", "shpxjvg", "phz", "wvmm", "fxnax"};

    private static final Pattern SLURS = build(SLURS_ROT13);
    private static final Pattern SLURS_AND_SWEARS = build(SLURS_ROT13, SWEARS_ROT13);

    private ProfanityFilter() {
    }

    public static String filter(String text, ProfanityLevel level) {
        if (text == null || text.isEmpty() || level == ProfanityLevel.NONE) {
            return text;
        }
        Pattern pattern = level == ProfanityLevel.MAXIMUM ? SLURS_AND_SWEARS : SLURS;
        String normalized = normalize(text);
        Matcher matcher = pattern.matcher(normalized);
        StringBuilder out = null;
        int copiedUpTo = 0;
        while (matcher.find()) {
            if (out == null) {
                out = new StringBuilder(text.length());
            }
            out.append(text, copiedUpTo, matcher.start());
            out.append(Compat.repeat("*", matcher.end() - matcher.start()));
            copiedUpTo = matcher.end();
        }
        if (out == null) {
            return text;
        }
        out.append(text, copiedUpTo, text.length());
        return out.toString();
    }

    private static String normalize(String text) {
        char[] chars = text.toLowerCase().toCharArray();
        for (int i = 0; i < chars.length; i++) {
            boolean letterBefore = i > 0 && Character.isLetter(chars[i - 1]);
            boolean letterAfter = i + 1 < chars.length && Character.isLetter(chars[i + 1]);
            switch (chars[i]) {
                case '4': chars[i] = 'a'; break;
                case '3': chars[i] = 'e'; break;
                case '1': chars[i] = 'i'; break;
                case '0': chars[i] = 'o'; break;
                case '5': chars[i] = 's'; break;
                case '7': chars[i] = 't'; break;
                case '@': chars[i] = letterAfter ? 'a' : chars[i]; break;
                case '$': chars[i] = letterAfter ? 's' : chars[i]; break;
                case '+': chars[i] = letterAfter ? 't' : chars[i]; break;
                case '!':
                case '|': chars[i] = letterBefore && letterAfter ? 'i' : chars[i]; break;
                default: {
                } break;
            }
        }
        return new String(chars);
    }

    private static Pattern build(String[]... encodedLists) {
        StringBuilder alternatives = new StringBuilder();
        for (String[] list : encodedLists) {
            for (String encoded : list) {
                if (alternatives.length() > 0) {
                    alternatives.append('|');
                }
                for (char c : rot13(encoded).toCharArray()) {
                    alternatives.append(c).append('+');
                }
            }
        }
        return Pattern.compile("(?<![a-z0-9])(?:" + alternatives + ")(?:s|es|ed|er|ers|ing|in|y)?(?![a-z0-9])");
    }

    private static String rot13(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            if (c >= 'a' && c <= 'z') {
                out.append((char) ('a' + (c - 'a' + 13) % 26));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
