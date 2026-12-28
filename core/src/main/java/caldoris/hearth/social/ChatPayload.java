package caldoris.hearth.social;

import caldoris.hearth.util.Json;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.UUID;

public final class ChatPayload {
    public enum Kind {MESSAGE, EDIT, DELETE, READ, PIN, PURGE, CHUNK}

    public static final class Reply {
        private final String id;
        private final String author;
        private final String text;

        public Reply(String id, String author, String text) {
            this.id = id;
            this.author = author;
            this.text = text;
        }

        public String id() { return id; }

        public String author() { return author; }

        public String text() { return text; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Reply)) return false;
            Reply that = (Reply) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(author, that.author) && java.util.Objects.equals(text, that.text);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, author, text });
        }

        @Override
        public String toString() {
            return "Reply[" + "id=" + id + ", " + "author=" + author + ", " + "text=" + text + "]";
        }
    }

    public static final class Image {
        private final String id;
        private final int width;
        private final int height;
        private final String base64;

        public Image(String id, int width, int height, String base64) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.base64 = base64;
        }

        public String id() { return id; }

        public int width() { return width; }

        public int height() { return height; }

        public String base64() { return base64; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Image)) return false;
            Image that = (Image) o;
            return java.util.Objects.equals(id, that.id) && width == that.width && height == that.height && java.util.Objects.equals(base64, that.base64);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, width, height, base64 });
        }

        @Override
        public String toString() {
            return "Image[" + "id=" + id + ", " + "width=" + width + ", " + "height=" + height + ", " + "base64=" + base64 + "]";
        }
    }

    public static final class Parsed {
        private final Kind kind;
        private final String id;
        private final String refId;
        private final String text;
        private final Reply reply;
        private final Image image;

        public Parsed(Kind kind, String id, String refId, String text, Reply reply, Image image) {
            this.kind = kind;
            this.id = id;
            this.refId = refId;
            this.text = text;
            this.reply = reply;
            this.image = image;
        }

        public Kind kind() { return kind; }

        public String id() { return id; }

        public String refId() { return refId; }

        public String text() { return text; }

        public Reply reply() { return reply; }

        public Image image() { return image; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Parsed)) return false;
            Parsed that = (Parsed) o;
            return java.util.Objects.equals(kind, that.kind) && java.util.Objects.equals(id, that.id) && java.util.Objects.equals(refId, that.refId) && java.util.Objects.equals(text, that.text) && java.util.Objects.equals(reply, that.reply) && java.util.Objects.equals(image, that.image);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { kind, id, refId, text, reply, image });
        }

        @Override
        public String toString() {
            return "Parsed[" + "kind=" + kind + ", " + "id=" + id + ", " + "refId=" + refId + ", " + "text=" + text + ", " + "reply=" + reply + ", " + "image=" + image + "]";
        }
    }

    private static final String MARKER = "\u0001SS1";

    private ChatPayload() {
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public static String message(String id, String text) {
        return message(id, text, null, null);
    }

    public static String message(String id, String text, Reply reply, Image image) {
        JsonObject json = base("m", id);
        json.addProperty("t", text == null ? "" : text);
        if (reply != null && reply.id() != null) {
            json.addProperty("q", reply.id());
            json.addProperty("qa", reply.author() == null ? "" : reply.author());
            json.addProperty("qt", reply.text() == null ? "" : reply.text());
        }
        if (image != null && image.id() != null) {
            json.addProperty("mi", image.id());
            json.addProperty("mw", image.width());
            json.addProperty("mh", image.height());
            if (image.base64() != null) {
                json.addProperty("md", image.base64());
            }
        }
        return MARKER + json;
    }

    public static String edit(String id, String refId, String newText) {
        JsonObject json = base("e", id);
        json.addProperty("r", refId);
        json.addProperty("t", newText);
        return MARKER + json;
    }

    public static String delete(String id, String refId) {
        JsonObject json = base("d", id);
        json.addProperty("r", refId);
        return MARKER + json;
    }

    public static String read(String id, String upToId) {
        JsonObject json = base("r", id);
        json.addProperty("r", upToId);
        return MARKER + json;
    }

    public static String pin(String id, String refId, boolean on) {
        JsonObject json = base("p", id);
        json.addProperty("r", refId);
        json.addProperty("t", on ? "1" : "0");
        return MARKER + json;
    }

    public static String chunk(String id, String imageId, int index, int count, String base64) {
        JsonObject json = base("c", id);
        json.addProperty("r", imageId);
        json.addProperty("ci", index);
        json.addProperty("cn", count);
        json.addProperty("t", base64);
        return MARKER + json;
    }

    public static String purge(String id) {
        return MARKER + base("x", id);
    }

    private static JsonObject base(String kind, String id) {
        JsonObject json = new JsonObject();
        json.addProperty("k", kind);
        json.addProperty("i", id);
        return json;
    }

    public static Parsed parse(String plaintext) {
        if (plaintext == null || !plaintext.startsWith(MARKER)) {
            return new Parsed(Kind.MESSAGE, null, null, plaintext == null ? "" : plaintext, null, null);
        }
        try {
            JsonObject json = Json.parse(plaintext.substring(MARKER.length())).getAsJsonObject();
            String kind = json.get("k").getAsString();
            String id = string(json, "i");
            String ref = string(json, "r");
            String text = json.has("t") ? json.get("t").getAsString() : "";
            switch (kind) {
                case "e": return new Parsed(Kind.EDIT, id, ref, text, null, null);
                case "d": return new Parsed(Kind.DELETE, id, ref, "", null, null);
                case "r": return new Parsed(Kind.READ, id, ref, "", null, null);
                case "p": return new Parsed(Kind.PIN, id, ref, text, null, null);
                case "x": return new Parsed(Kind.PURGE, id, null, "", null, null);
                case "c": return new Parsed(Kind.CHUNK, id, ref, text, null,
                        new Image(ref, json.has("ci") ? json.get("ci").getAsInt() : 0,
                                json.has("cn") ? json.get("cn").getAsInt() : 1, null));
                default: {
                    Reply reply = json.has("q") ? new Reply(string(json, "q"), string(json, "qa"), string(json, "qt")) : null;
                    Image image = json.has("mi")
                            ? new Image(string(json, "mi"), json.has("mw") ? json.get("mw").getAsInt() : 0,
                            json.has("mh") ? json.get("mh").getAsInt() : 0, string(json, "md"))
                            : null;
                    return new Parsed(Kind.MESSAGE, id, null, text, reply, image);
                }
            }
        } catch (RuntimeException e) {
            return new Parsed(Kind.MESSAGE, null, null, plaintext, null, null);
        }
    }

    private static String string(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : null;
    }
}
