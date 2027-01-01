package caldoris.hearth.skin.editor;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class EditorWorkspace {
    public static final class Loaded {
        private final List<SkinDoc> docs;
        private final int active;

        public Loaded(List<SkinDoc> docs, int active) {
            this.docs = docs;
            this.active = active;
        }

        public List<SkinDoc> docs() { return docs; }

        public int active() { return active; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Loaded)) return false;
            Loaded that = (Loaded) o;
            return java.util.Objects.equals(docs, that.docs) && active == that.active;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { docs, active });
        }

        @Override
        public String toString() {
            return "Loaded[" + "docs=" + docs + ", " + "active=" + active + "]";
        }
    }

    private EditorWorkspace() {
    }

    private static Path file(boolean capes) {
        return Platform.get().configDir().resolve("hearth").resolve(capes ? "cape-editor-workspace.json" : "skin-editor-workspace.json");
    }

    public static void save(List<SkinDoc> docs, int active, boolean capes) {
        try {
            JsonArray array = new JsonArray();
            for (SkinDoc doc : docs) {
                JsonObject o = new JsonObject();
                o.addProperty("name", doc.name);
                o.addProperty("slim", doc.slim);
                if (doc.libraryId != null) {
                    o.addProperty("libraryId", doc.libraryId);
                }
                o.addProperty("png", Base64.getEncoder().encodeToString(doc.toPng()));
                array.add(o);
            }
            JsonObject root = new JsonObject();
            root.add("skins", array);
            root.addProperty("active", active);
            Files.createDirectories(file(capes).getParent());
            Compat.writeString(file(capes), root.toString());
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't save the skin editor workspace: " + e);
        }
    }

    public static Loaded load(boolean capes) {
        try {
            if (!Files.exists(file(capes))) {
                return null;
            }
            JsonObject root = Json.parse(Compat.readString(file(capes))).getAsJsonObject();
            List<SkinDoc> docs = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("skins")) {
                JsonObject o = element.getAsJsonObject();
                SkinDoc doc = SkinDoc.fromPng(Base64.getDecoder().decode(o.get("png").getAsString()),
                        o.get("name").getAsString(), o.get("slim").getAsBoolean());
                if (o.has("libraryId")) {
                    doc.libraryId = o.get("libraryId").getAsString();
                }
                docs.add(doc);
            }
            if (docs.isEmpty()) {
                return null;
            }
            int active = root.has("active") ? root.get("active").getAsInt() : 0;
            return new Loaded(docs, Math.max(0, Math.min(docs.size() - 1, active)));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
