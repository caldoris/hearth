package caldoris.hearth.backend;

import caldoris.hearth.util.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import caldoris.hearth.identity.LocalKeyStore;

import java.io.IOException;
import java.net.URI;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FirebaseRestClient {
    private static final String IDENTITY_TOOLKIT_BASE = "https://identitytoolkit.googleapis.com/v1";
    private static final String SECURE_TOKEN_BASE = "https://securetoken.googleapis.com/v1";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static final class FirestoreDoc {
        private final String id;
        private final Map<String, Object> fields;

        public FirestoreDoc(String id, Map<String, Object> fields) {
            this.id = id;
            this.fields = fields;
        }

        public String id() { return id; }

        public Map<String, Object> fields() { return fields; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FirestoreDoc)) return false;
            FirestoreDoc that = (FirestoreDoc) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(fields, that.fields);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, fields });
        }

        @Override
        public String toString() {
            return "FirestoreDoc[" + "id=" + id + ", " + "fields=" + fields + "]";
        }
    }

    private static final long LOGIN_RETRY_BACKOFF_MILLIS = 60_000L;
    private long lastLoginFailureMillis = 0L;
    private long lastLoginRetryDelayMillis = LOGIN_RETRY_BACKOFF_MILLIS;
    private IOException lastLoginFailure;

    public synchronized String ensureAuthToken() throws IOException, InterruptedException {
        LocalKeyStore store = LocalKeyStore.get();
        String expectedUid = caldoris.hearth.identity.PlayerIdentity.localUuid().toString();

        if (!expectedUid.equals(store.firebaseLocalId()) || store.firebaseRefreshToken() == null) {
            signInWithMinecraft();
            return store.firebaseIdToken();
        }

        long fiveMinutesMillis = 5 * 60 * 1000L;
        if (store.firebaseIdToken() != null && System.currentTimeMillis() < store.firebaseTokenExpiresAtMillis() - fiveMinutesMillis) {
            return store.firebaseIdToken();
        }

        refreshIdTokenWithRetries();
        return store.firebaseIdToken();
    }

    private void signInWithMinecraft() throws IOException, InterruptedException {
        if (lastLoginFailure != null && System.currentTimeMillis() - lastLoginFailureMillis < lastLoginRetryDelayMillis) {
            throw lastLoginFailure;
        }
        try {
            String customToken = MinecraftLogin.fetchFirebaseCustomToken(http);
            JsonObject body = new JsonObject();
            body.addProperty("token", customToken);
            body.addProperty("returnSecureToken", true);

            JsonObject response = post(IDENTITY_TOOLKIT_BASE + "/accounts:signInWithCustomToken?key=" + FirebaseConfig.API_KEY, body, null);
            long expiresInSeconds = response.has("expiresIn") ? Long.parseLong(response.get("expiresIn").getAsString()) : 3600;
            LocalKeyStore.get().saveFirebaseAuth(
                    caldoris.hearth.identity.PlayerIdentity.localUuid().toString(),
                    response.get("idToken").getAsString(),
                    response.get("refreshToken").getAsString(),
                    System.currentTimeMillis() + expiresInSeconds * 1000);
            lastLoginFailure = null;
        } catch (IOException e) {
            MinecraftLogin.LoginVerificationException login;
            rememberLoginFailure(e, (e instanceof MinecraftLogin.LoginVerificationException && (login = (MinecraftLogin.LoginVerificationException) e) != null)
                    ? login.retryDelayMillis() : LOGIN_RETRY_BACKOFF_MILLIS);
            throw e;
        } catch (RuntimeException e) {
            IOException wrapped = new IOException("Unexpected answer while signing in to Firebase: " + e, e);
            rememberLoginFailure(wrapped, LOGIN_RETRY_BACKOFF_MILLIS);
            throw wrapped;
        }
    }

    private void rememberLoginFailure(IOException failure, long retryDelayMillis) {
        lastLoginFailure = failure;
        lastLoginFailureMillis = System.currentTimeMillis();
        lastLoginRetryDelayMillis = retryDelayMillis;
    }

    private void refreshIdTokenWithRetries() throws IOException, InterruptedException {
        IOException lastFailure = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                refreshIdToken();
                return;
            } catch (IOException e) {
                lastFailure = e;
                Thread.sleep(500L * (attempt + 1));
            }
        }
        throw new IOException("Couldn't refresh your Hearth login after 3 tries - "
                + "this is a network problem, not something wrong with your account. "
                + "It will keep retrying on its own; if this persists, check your internet connection.", lastFailure);
    }

    private void refreshIdToken() throws IOException, InterruptedException {
        LocalKeyStore store = LocalKeyStore.get();
        String form = "grant_type=refresh_token&refresh_token=" + store.firebaseRefreshToken();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(SECURE_TOKEN_BASE + "/token?key=" + FirebaseConfig.API_KEY))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            String body = response.body();
            boolean genuinelyInvalid = body != null && (body.contains("INVALID_REFRESH_TOKEN")
                    || body.contains("TOKEN_EXPIRED") || body.contains("USER_NOT_FOUND") || body.contains("USER_DISABLED")
                    || body.contains("PROJECT_NUMBER_MISMATCH") || body.contains("CREDENTIAL_MISMATCH"));
            if (genuinelyInvalid) {
                signInWithMinecraft();
                return;
            }
            throw new IOException("Firebase token refresh failed (" + response.statusCode() + "): " + body);
        }
        JsonObject json = Json.parse(response.body()).getAsJsonObject();
        long expiresInSeconds = json.has("expires_in") ? Long.parseLong(json.get("expires_in").getAsString()) : 3600;
        store.saveFirebaseAuth(store.firebaseLocalId(), json.get("id_token").getAsString(),
                json.get("refresh_token").getAsString(), System.currentTimeMillis() + expiresInSeconds * 1000);
    }

    public void upsertDocument(String relativePath, Map<String, Object> fields) throws IOException, InterruptedException {
        String token = ensureAuthToken();
        JsonObject body = new JsonObject();
        body.add("fields", encodeFields(fields));

        StringBuilder url = new StringBuilder(firestoreUrl(relativePath)).append("?");
        for (String key : fields.keySet()) {
            url.append("updateMask.fieldPaths=").append(urlEncode(key)).append("&");
        }

        patch(url.toString(), body, token);
    }

    public void upsertWithServerTime(String relativePath, String timeField, Map<String, Object> otherFields)
            throws IOException, InterruptedException {
        String token = ensureAuthToken();
        JsonObject update = new JsonObject();
        update.addProperty("name", "projects/" + FirebaseConfig.PROJECT_ID + "/databases/(default)/documents/" + relativePath);
        update.add("fields", encodeFields(otherFields));
        JsonArray maskPaths = new JsonArray();
        for (String key : otherFields.keySet()) {
            maskPaths.add(new com.google.gson.JsonPrimitive(key));
        }
        JsonObject mask = new JsonObject();
        mask.add("fieldPaths", maskPaths);
        JsonObject transform = new JsonObject();
        transform.addProperty("fieldPath", timeField);
        transform.addProperty("setToServerValue", "REQUEST_TIME");
        JsonArray transforms = new JsonArray();
        transforms.add(transform);
        JsonObject write = new JsonObject();
        write.add("update", update);
        write.add("updateMask", mask);
        write.add("updateTransforms", transforms);
        JsonArray writes = new JsonArray();
        writes.add(write);
        JsonObject body = new JsonObject();
        body.add("writes", writes);
        post("https://firestore.googleapis.com/v1/projects/" + FirebaseConfig.PROJECT_ID + "/databases/(default)/documents:commit",
                body, token);
    }

    public FirestoreDoc getDocument(String relativePath) throws IOException, InterruptedException {
        String token = ensureAuthToken();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(firestoreUrl(relativePath)))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            return null;
        }
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Firestore GET failed (" + response.statusCode() + "): " + response.body());
        }
        JsonObject json = Json.parse(response.body()).getAsJsonObject();
        return toDoc(json);
    }

    public void deleteDocument(String relativePath) throws IOException, InterruptedException {
        String token = ensureAuthToken();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(firestoreUrl(relativePath)))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token)
                .DELETE()
                .build();
        http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    public String createDocument(String collectionRelativePath, Map<String, Object> fields) throws IOException, InterruptedException {
        String token = ensureAuthToken();
        JsonObject body = new JsonObject();
        body.add("fields", encodeFields(fields));
        JsonObject response = post(firestoreUrl(collectionRelativePath), body, token);
        String name = response.get("name").getAsString();
        return name.substring(name.lastIndexOf('/') + 1);
    }

    public List<FirestoreDoc> queryEquals(String parentRelativePath, String collectionId, String fieldPath, Object value)
            throws IOException, InterruptedException {
        return queryWhere(parentRelativePath, collectionId, fieldPath, "EQUAL", value);
    }

    public List<FirestoreDoc> queryArrayContains(String parentRelativePath, String collectionId, String fieldPath, Object value)
            throws IOException, InterruptedException {
        return queryWhere(parentRelativePath, collectionId, fieldPath, "ARRAY_CONTAINS", value);
    }

    private List<FirestoreDoc> queryWhere(String parentRelativePath, String collectionId, String fieldPath, String op, Object value)
            throws IOException, InterruptedException {
        String token = ensureAuthToken();

        JsonObject fieldFilter = new JsonObject();
        JsonObject field = new JsonObject();
        field.addProperty("fieldPath", fieldPath);
        fieldFilter.add("field", field);
        fieldFilter.addProperty("op", op);
        fieldFilter.add("value", encodeValue(value));

        JsonObject where = new JsonObject();
        where.add("fieldFilter", fieldFilter);

        JsonObject collectionSelector = new JsonObject();
        collectionSelector.addProperty("collectionId", collectionId);

        JsonObject structuredQuery = new JsonObject();
        JsonArray from = new JsonArray();
        from.add(collectionSelector);
        structuredQuery.add("from", from);
        structuredQuery.add("where", where);

        JsonObject body = new JsonObject();
        body.add("structuredQuery", structuredQuery);

        String url = parentRelativePath == null || parentRelativePath.isEmpty()
                ? firestoreRunQueryRootUrl()
                : firestoreUrl(parentRelativePath) + ":runQuery";

        return queryEqualsRaw(url, body, token);
    }

    private List<FirestoreDoc> queryEqualsRaw(String url, JsonObject body, String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Firestore query failed (" + response.statusCode() + "): " + response.body());
        }
        List<FirestoreDoc> results = new ArrayList<>();
        JsonArray array = Json.parse(response.body()).getAsJsonArray();
        for (JsonElement element : array) {
            JsonObject obj = element.getAsJsonObject();
            if (obj.has("document")) {
                results.add(toDoc(obj.getAsJsonObject("document")));
            }
        }
        return results;
    }

    private String firestoreRunQueryRootUrl() {
        return "https://firestore.googleapis.com/v1/projects/" + FirebaseConfig.PROJECT_ID
                + "/databases/(default)/documents:runQuery";
    }

    private String firestoreUrl(String relativePath) {
        return "https://firestore.googleapis.com/v1/projects/" + FirebaseConfig.PROJECT_ID
                + "/databases/(default)/documents/" + relativePath;
    }

    private JsonObject post(String url, JsonObject body, String token) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Request to " + url + " failed (" + response.statusCode() + "): " + response.body());
        }
        return Json.parse(response.body()).getAsJsonObject();
    }

    private void patch(String url, JsonObject body, String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Firestore PATCH failed (" + response.statusCode() + "): " + response.body());
        }
    }

    private FirestoreDoc toDoc(JsonObject document) {
        String name = document.get("name").getAsString();
        String id = name.substring(name.lastIndexOf('/') + 1);
        Map<String, Object> fields = new LinkedHashMap<>();
        if (document.has("fields")) {
            JsonObject fieldsJson = document.getAsJsonObject("fields");
            for (String key : Json.keys(fieldsJson)) {
                fields.put(key, decodeValue(fieldsJson.getAsJsonObject(key)));
            }
        }
        return new FirestoreDoc(id, fields);
    }

    private JsonObject encodeFields(Map<String, Object> fields) {
        JsonObject json = new JsonObject();
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            json.add(entry.getKey(), encodeValue(entry.getValue()));
        }
        return json;
    }

    @SuppressWarnings("unchecked")
    private JsonObject encodeValue(Object value) {
        JsonObject wrapped = new JsonObject();
        if (value == null) {
            wrapped.add("nullValue", null);
        } else if (value instanceof String) {
            wrapped.addProperty("stringValue", (String) value);
        } else if (value instanceof Boolean) {
            wrapped.addProperty("booleanValue", (Boolean) value);
        } else if (value instanceof Integer || value instanceof Long) {
            wrapped.addProperty("integerValue", value.toString());
        } else if (value instanceof Double || value instanceof Float) {
            wrapped.addProperty("doubleValue", ((Number) value).doubleValue());
        } else if (value instanceof Map) {
            JsonObject mapValue = new JsonObject();
            mapValue.add("fields", encodeFields((Map<String, Object>) value));
            wrapped.add("mapValue", mapValue);
        } else if (value instanceof List) {
            JsonArray values = new JsonArray();
            for (Object item : (List<Object>) value) {
                values.add(encodeValue(item));
            }
            JsonObject arrayValue = new JsonObject();
            arrayValue.add("values", values);
            wrapped.add("arrayValue", arrayValue);
        } else {
            throw new IllegalArgumentException("Unsupported Firestore value type: " + value.getClass());
        }
        return wrapped;
    }

    private Object decodeValue(JsonObject wrapped) {
        if (wrapped.has("stringValue")) {
            return wrapped.get("stringValue").getAsString();
        } else if (wrapped.has("booleanValue")) {
            return wrapped.get("booleanValue").getAsBoolean();
        } else if (wrapped.has("integerValue")) {
            return wrapped.get("integerValue").getAsLong();
        } else if (wrapped.has("doubleValue")) {
            return wrapped.get("doubleValue").getAsDouble();
        } else if (wrapped.has("timestampValue")) {
            try {
                return java.time.Instant.parse(wrapped.get("timestampValue").getAsString()).toEpochMilli();
            } catch (RuntimeException e) {
                return null;
            }
        } else if (wrapped.has("mapValue")) {
            Map<String, Object> map = new LinkedHashMap<>();
            JsonObject mapFields = wrapped.getAsJsonObject("mapValue");
            if (mapFields.has("fields")) {
                JsonObject fieldsJson = mapFields.getAsJsonObject("fields");
                for (String key : Json.keys(fieldsJson)) {
                    map.put(key, decodeValue(fieldsJson.getAsJsonObject(key)));
                }
            }
            return map;
        } else if (wrapped.has("arrayValue")) {
            List<Object> list = new ArrayList<>();
            JsonObject arrayValue = wrapped.getAsJsonObject("arrayValue");
            if (arrayValue.has("values")) {
                for (JsonElement element : arrayValue.getAsJsonArray("values")) {
                    list.add(decodeValue(element.getAsJsonObject()));
                }
            }
            return list;
        }
        return null;
    }

    private static String urlEncode(String value) {
        return caldoris.hearth.util.Compat.urlEncode(value);
    }
}
