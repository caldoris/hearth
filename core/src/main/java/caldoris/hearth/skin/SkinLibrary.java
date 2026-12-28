package caldoris.hearth.skin;

import caldoris.hearth.util.Compat;
import caldoris.hearth.backend.FirebaseRestClient;
import caldoris.hearth.social.SocialService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SkinLibrary {
    public static final int MAX_SKINS = 30;
    public static final int MAX_NAME_LENGTH = 32;

    public static final class LibrarySkin {
        private final String id;
        private final String name;
        private final SkinUploader.Model model;
        private final byte[] png;
        private final long createdAt;
        private final String mojangUrl;

        public LibrarySkin(String id, String name, SkinUploader.Model model, byte[] png, long createdAt, String mojangUrl) {
            this.id = id;
            this.name = name;
            this.model = model;
            this.png = png;
            this.createdAt = createdAt;
            this.mojangUrl = mojangUrl;
        }

        public String id() { return id; }

        public String name() { return name; }

        public SkinUploader.Model model() { return model; }

        public byte[] png() { return png; }

        public long createdAt() { return createdAt; }

        public String mojangUrl() { return mojangUrl; }

        public LibrarySkin withName(String newName) {
            return new LibrarySkin(id, newName, model, png, createdAt, mojangUrl);
        }

        public LibrarySkin withModel(SkinUploader.Model newModel) {
            return new LibrarySkin(id, name, newModel, png, createdAt, mojangUrl);
        }

        public LibrarySkin withMojangUrl(String newUrl) {
            return new LibrarySkin(id, name, model, png, createdAt, newUrl);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof LibrarySkin)) return false;
            LibrarySkin that = (LibrarySkin) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(name, that.name) && java.util.Objects.equals(model, that.model) && java.util.Objects.equals(png, that.png) && createdAt == that.createdAt && java.util.Objects.equals(mojangUrl, that.mojangUrl);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, name, model, png, createdAt, mojangUrl });
        }

        @Override
        public String toString() {
            return "LibrarySkin[" + "id=" + id + ", " + "name=" + name + ", " + "model=" + model + ", " + "png=" + png + ", " + "createdAt=" + createdAt + ", " + "mojangUrl=" + mojangUrl + "]";
        }
    }

    public static class LibraryException extends Exception {
        public LibraryException(String message) {
            super(message);
        }
    }

    private SkinLibrary() {
    }

    public static List<LibrarySkin> list() throws IOException, InterruptedException {
        List<LibrarySkin> skins = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : SocialService.get().backend().listSkinLibraryDocs()) {
            try {
                Map<String, Object> f = doc.fields();
                String s;
                String name = (f.get("name") instanceof String && (s = (String) f.get("name")) != null) ? s : "Skin";
                String v;
                SkinUploader.Model model = SkinUploader.Model.fromApiName((f.get("variant") instanceof String && (v = (String) f.get("variant")) != null) ? v : "classic");
                byte[] png = Base64.getDecoder().decode((String) f.get("png"));
                Number n;
                long createdAt = (f.get("createdAt") instanceof Number && (n = (Number) f.get("createdAt")) != null) ? n.longValue() : 0L;
                String u;
                String mojangUrl = (f.get("mojangUrl") instanceof String && (u = (String) f.get("mojangUrl")) != null) && !Compat.isBlank(u) ? u : null;
                skins.add(new LibrarySkin(doc.id(), name, model, png, createdAt, mojangUrl));
            } catch (RuntimeException e) {
            }
        }
        skins.sort((a, b) -> Long.compare(a.createdAt(), b.createdAt()));
        return skins;
    }

    public static LibrarySkin add(String name, SkinUploader.Model model, byte[] png, String mojangUrl)
            throws IOException, InterruptedException, LibraryException {
        if (list().size() >= MAX_SKINS) {
            throw new LibraryException("Your library is full (" + MAX_SKINS + " skins). Delete one first.");
        }
        String cleanName = cleanName(name, "My skin");
        String id = SocialService.get().backend().addSkinLibraryDoc(cleanName, model.apiName(),
                Base64.getEncoder().encodeToString(png), mojangUrl);
        return new LibrarySkin(id, cleanName, model, png, System.currentTimeMillis(), mojangUrl);
    }

    public static void rename(String id, String newName) throws IOException, InterruptedException {
        Map<String, Object> changes = new HashMap<>();
        changes.put("name", cleanName(newName, "My skin"));
        SocialService.get().backend().updateSkinLibraryDoc(id, changes);
    }

    public static void setModel(String id, SkinUploader.Model model) throws IOException, InterruptedException {
        Map<String, Object> changes = new HashMap<>();
        changes.put("variant", model.apiName());
        changes.put("mojangUrl", "");
        SocialService.get().backend().updateSkinLibraryDoc(id, changes);
    }

    public static void setMojangUrl(String id, String url) throws IOException, InterruptedException {
        Map<String, Object> changes = new HashMap<>();
        changes.put("mojangUrl", url == null ? "" : url);
        SocialService.get().backend().updateSkinLibraryDoc(id, changes);
    }

    public static void delete(String id) throws IOException, InterruptedException {
        SocialService.get().backend().deleteSkinLibraryDoc(id);
    }

    public static String cleanName(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String cleaned = Compat.strip(raw.replaceAll("\\p{Cntrl}", "").replaceAll("\\s+", " "));
        if (cleaned.length() > MAX_NAME_LENGTH) {
            cleaned = Compat.strip(cleaned.substring(0, MAX_NAME_LENGTH));
        }
        return cleaned.isEmpty() ? fallback : cleaned;
    }
}
