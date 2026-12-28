package caldoris.hearth.identity;

import caldoris.hearth.util.Json;
import caldoris.hearth.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import caldoris.hearth.crypto.CryptoBox;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.Base64;

public final class LocalKeyStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static LocalKeyStore instance;

    private final Path filePath;
    private JsonObject data;
    private KeyPair identityKeyPair;

    private LocalKeyStore(Path filePath) {
        this.filePath = filePath;
        load();
    }

    public static synchronized LocalKeyStore get() {
        if (instance == null) {
            Path dir = Platform.get().configDir().resolve("hearth");
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new IllegalStateException("Could not create config directory for Hearth", e);
            }
            instance = new LocalKeyStore(dir.resolve("identity.json"));
        }
        return instance;
    }

    private void load() {
        if (Files.exists(filePath)) {
            try (Reader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
                data = GSON.fromJson(reader, JsonObject.class);
            } catch (IOException e) {
                data = null;
            }
        }
        if (data == null) {
            data = new JsonObject();
        }
        ensureIdentityKeyPair();
    }

    private synchronized void save() {
        try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
            GSON.toJson(data, writer);
        } catch (IOException e) {
            throw new IllegalStateException("Could not save Hearth identity file", e);
        }
    }

    private void ensureIdentityKeyPair() {
        if (data.has("privateKey") && data.has("publicKey")) {
            try {
                byte[] privBytes = Base64.getDecoder().decode(data.get("privateKey").getAsString());
                PrivateKey privateKey = CryptoBox.decodePrivateKey(privBytes);
                identityKeyPair = new KeyPair(CryptoBox.decodePublicKey(data.get("publicKey").getAsString()), privateKey);
                return;
            } catch (Exception ignored) {
            }
        }

        identityKeyPair = CryptoBox.generateIdentityKeyPair();
        data.addProperty("privateKey", Base64.getEncoder().encodeToString(identityKeyPair.getPrivate().getEncoded()));
        data.addProperty("publicKey", CryptoBox.encodePublicKey(identityKeyPair.getPublic()));
        save();
    }

    public synchronized KeyPair identityKeyPair() {
        KeyPair linked = accountIdentityKeyPair();
        return linked != null ? linked : identityKeyPair;
    }

    public String publicKeyBase64() {
        return CryptoBox.encodePublicKey(identityKeyPair().getPublic());
    }

    public KeyPair installIdentityKeyPair() {
        return identityKeyPair;
    }

    private KeyPair accountIdentityKeyPair() {
        JsonObject account = accountState(false);
        if (account == null || !account.has("identityPrivateKey") || !account.has("identityPublicKey")) {
            return null;
        }
        try {
            byte[] privBytes = Base64.getDecoder().decode(account.get("identityPrivateKey").getAsString());
            PrivateKey privateKey = CryptoBox.decodePrivateKey(privBytes);
            return new KeyPair(CryptoBox.decodePublicKey(account.get("identityPublicKey").getAsString()), privateKey);
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized void saveAccountIdentity(String privateKeyBase64, String publicKeyBase64) {
        JsonObject account = accountState(true);
        if (account == null) {
            throw new IllegalStateException("No logged-in account to save a linked identity for");
        }
        account.addProperty("identityPrivateKey", privateKeyBase64);
        account.addProperty("identityPublicKey", publicKeyBase64);
        save();
    }

    public synchronized String firebaseLocalId() {
        return accountString("firebaseLocalId");
    }

    public synchronized String firebaseIdToken() {
        return accountString("firebaseIdToken");
    }

    public synchronized String firebaseRefreshToken() {
        return accountString("firebaseRefreshToken");
    }

    public synchronized long firebaseTokenExpiresAtMillis() {
        JsonObject account = accountState(false);
        return account != null && account.has("firebaseTokenExpiresAt") ? account.get("firebaseTokenExpiresAt").getAsLong() : 0L;
    }

    public synchronized void saveFirebaseAuth(String localId, String idToken, String refreshToken, long expiresAtMillis) {
        JsonObject account = accountState(true);
        if (account == null) {
            return;
        }
        account.addProperty("firebaseLocalId", localId);
        account.addProperty("firebaseIdToken", idToken);
        account.addProperty("firebaseRefreshToken", refreshToken);
        account.addProperty("firebaseTokenExpiresAt", expiresAtMillis);
        save();
    }

    private String accountString(String key) {
        JsonObject account = accountState(false);
        return account != null && account.has(key) && !account.get(key).isJsonNull() ? account.get(key).getAsString() : null;
    }

    private JsonObject accountState(boolean create) {
        if (!PlayerIdentity.isReady()) {
            return null;
        }
        String key = PlayerIdentity.localUuid().toString();
        if (!data.has("accounts") || !data.get("accounts").isJsonObject()) {
            if (!create) {
                return null;
            }
            data.add("accounts", new JsonObject());
        }
        JsonObject accounts = data.getAsJsonObject("accounts");
        if (!accounts.has(key) || !accounts.get(key).isJsonObject()) {
            if (!create) {
                return null;
            }
            accounts.add(key, new JsonObject());
        }
        return accounts.getAsJsonObject(key);
    }

    public synchronized String presence() {
        JsonObject account = accountState(false);
        return account != null && account.has("presence") ? account.get("presence").getAsString() : "ONLINE";
    }

    public synchronized void savePresence(String presence) {
        JsonObject account = accountState(true);
        if (account == null) {
            return;
        }
        account.addProperty("presence", presence);
        save();
    }

    public synchronized String settingsJson() {
        JsonObject account = accountState(false);
        return account != null && account.has("settingsJson") ? account.get("settingsJson").getAsString() : null;
    }

    public synchronized void saveSettingsJson(String json) {
        JsonObject account = accountState(true);
        if (account == null) {
            return;
        }
        account.addProperty("settingsJson", json);
        save();
    }

    public synchronized JsonObject badgeState() {
        JsonObject account = accountState(false);
        return account != null && account.has("badgeState") && account.get("badgeState").isJsonObject()
                ? Json.deepCopy(account.getAsJsonObject("badgeState")) : new JsonObject();
    }

    public synchronized void saveBadgeState(JsonObject state) {
        JsonObject account = accountState(true);
        if (account == null) {
            return;
        }
        account.add("badgeState", state);
        save();
    }

    public String partyKeyBase64(String partyId) {
        if (!data.has("partyKeys")) {
            return null;
        }
        com.google.gson.JsonObject partyKeys = data.getAsJsonObject("partyKeys");
        return partyKeys.has(partyId) ? partyKeys.get(partyId).getAsString() : null;
    }

    public synchronized void savePartyKey(String partyId, String base64Key) {
        com.google.gson.JsonObject partyKeys = data.has("partyKeys")
                ? data.getAsJsonObject("partyKeys") : new com.google.gson.JsonObject();
        partyKeys.addProperty(partyId, base64Key);
        data.add("partyKeys", partyKeys);
        save();
    }

    public synchronized void removePartyKey(String partyId) {
        if (data.has("partyKeys")) {
            data.getAsJsonObject("partyKeys").remove(partyId);
            save();
        }
    }
}
