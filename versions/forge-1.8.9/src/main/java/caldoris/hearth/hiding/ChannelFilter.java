package caldoris.hearth.hiding;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ChannelFilter {
    public static final String BRAND = "MC|Brand";
    public static final String REGISTER = "REGISTER";
    public static final String VANILLA_BRAND = "vanilla";

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private ChannelFilter() {
    }

    public static final class Registered {
        public final boolean drop;
        public final boolean changed;
        public final byte[] payload;
        public final List<String> removed;
        public final int total;

        Registered(boolean drop, boolean changed, byte[] payload, List<String> removed, int total) {
            this.drop = drop;
            this.changed = changed;
            this.payload = payload;
            this.removed = Collections.unmodifiableList(removed);
            this.total = total;
        }
    }

    public static boolean isProtected(String channel) {
        String lower = channel.toLowerCase(Locale.ENGLISH);
        return lower.startsWith("fml") || lower.startsWith("mc|") || lower.equals("register") || lower.equals("unregister");
    }

    public static boolean belongsTo(String channel, String modId) {
        if (modId == null || modId.isEmpty()) {
            return false;
        }
        String lower = channel.toLowerCase(Locale.ENGLISH);
        String id = modId.toLowerCase(Locale.ENGLISH);
        if (lower.equals(id)) {
            return true;
        }
        if (lower.length() > id.length() && lower.startsWith(id)) {
            char next = lower.charAt(id.length());
            return next == '|' || next == ':' || next == '.' || next == '_' || next == '/';
        }
        return false;
    }

    public static Registered filterRegister(byte[] payload, Set<String> hiddenIds, boolean disguise) {
        List<String> names = splitChannels(payload);
        List<String> removed = new ArrayList<String>();
        if (disguise) {
            removed.addAll(names);
            return new Registered(true, !names.isEmpty(), new byte[0], removed, names.size());
        }
        List<String> kept = new ArrayList<String>();
        for (String name : names) {
            if (!isProtected(name) && matchesAny(name, hiddenIds)) {
                removed.add(name);
            } else {
                kept.add(name);
            }
        }
        if (removed.isEmpty()) {
            return new Registered(false, false, payload, removed, names.size());
        }
        if (kept.isEmpty()) {
            return new Registered(true, true, new byte[0], removed, names.size());
        }
        return new Registered(false, true, joinChannels(kept), removed, names.size());
    }

    private static boolean matchesAny(String channel, Set<String> ids) {
        for (String id : ids) {
            if (belongsTo(channel, id)) {
                return true;
            }
        }
        return false;
    }

    static List<String> splitChannels(byte[] payload) {
        List<String> names = new ArrayList<String>();
        int start = 0;
        for (int i = 0; i <= payload.length; i++) {
            if (i == payload.length || payload[i] == 0) {
                if (i > start) {
                    names.add(new String(payload, start, i - start, UTF_8));
                }
                start = i + 1;
            }
        }
        return names;
    }

    static byte[] joinChannels(List<String> names) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                out.write(0);
            }
            byte[] bytes = names.get(i).getBytes(UTF_8);
            out.write(bytes, 0, bytes.length);
        }
        return out.toByteArray();
    }

    public static String decodeBrand(byte[] payload) {
        int length = 0;
        int shift = 0;
        int index = 0;
        while (true) {
            if (index >= payload.length || shift > 28) {
                return null;
            }
            int b = payload[index++] & 0xFF;
            length |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                break;
            }
            shift += 7;
        }
        if (length < 0 || index + length > payload.length) {
            return null;
        }
        return new String(payload, index, length, UTF_8);
    }

    public static byte[] encodeBrand(String brand) {
        byte[] text = brand.getBytes(UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int length = text.length;
        while ((length & ~0x7F) != 0) {
            out.write((length & 0x7F) | 0x80);
            length >>>= 7;
        }
        out.write(length);
        out.write(text, 0, text.length);
        return out.toByteArray();
    }
}
