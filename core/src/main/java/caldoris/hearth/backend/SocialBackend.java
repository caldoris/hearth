package caldoris.hearth.backend;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import caldoris.hearth.backend.SocialModels.*;
import caldoris.hearth.crypto.CryptoBox;
import caldoris.hearth.identity.LocalKeyStore;
import caldoris.hearth.identity.PlayerIdentity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Base64;
import java.util.Collection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SocialBackend {
    public static final class BlockedException extends IOException {
        private final UUID target;
        private final String targetName;

        public BlockedException(UUID target, String targetName) {
            super((targetName == null || Compat.isBlank(targetName) ? "That player" : targetName) + " has you blocked, so you can't do this.");
            this.target = target;
            this.targetName = targetName;
        }

        public UUID target() {
            return target;
        }

        public String targetName() {
            return targetName;
        }
    }

    private final FirebaseRestClient client = new FirebaseRestClient();
    private final RealtimeSignals signals = new RealtimeSignals(client);

    public RealtimeSignals signals() {
        return signals;
    }
    private final Map<String, byte[]> sharedKeyCache = new HashMap<>();
    private final Map<String, byte[]> partyKeyCache = new HashMap<>();

    public void ensureRegistered() throws IOException, InterruptedException {
        UUID myUuid = PlayerIdentity.localUuid();
        String myUsername = PlayerIdentity.localUsername();

        adoptOrPublishAccountKey(myUuid);

        Map<String, Object> fields = new HashMap<>();
        fields.put("username", myUsername);
        fields.put("publicKey", LocalKeyStore.get().publicKeyBase64());
        client.upsertDocument("users/" + myUuid, fields);

        Map<String, Object> usernameFields = new HashMap<>();
        usernameFields.put("uuid", myUuid.toString());
        client.upsertDocument("usernames/" + myUsername.toLowerCase(), usernameFields);
    }

    public void setPresence(Presence presence) throws IOException, InterruptedException {
        publishPresenceWithoutSaving(presence);
        LocalKeyStore.get().savePresence(presence.name());
    }

    public void publishPresenceWithoutSaving(Presence presence) throws IOException, InterruptedException {
        boolean entering = presence == Presence.OFFLINE && lastPublished != null && lastPublished != Presence.OFFLINE;
        if (entering) {
            myOfflineSince = signals.serverNowMillis();
        }
        if (signals.putPresence(presence.name(), entering, hideLastSeen)) {
            lastPublished = presence;
            return;
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("presence", presence.name());
        fields.put("lastSeen", System.currentTimeMillis());
        client.upsertDocument("users/" + PlayerIdentity.localUuid(), fields);
    }

    public Map<UUID, RealtimeSignals.PresenceInfo> presenceOf(Collection<UUID> uuids) {
        return signals.getPresences(uuids);
    }

    public void heartbeat(Presence currentPresence) throws IOException, InterruptedException {
        setPresence(currentPresence);
    }

    private volatile boolean hideLastSeen;
    private volatile String playingWhere = "";
    private volatile Presence lastPublished;
    private volatile long myOfflineSince;

    public void setPresenceOptions(boolean hideLastSeen, String where) {
        this.hideLastSeen = hideLastSeen;
        this.playingWhere = where == null ? "" : where;
    }

    public boolean hideLastSeen() {
        return hideLastSeen;
    }

    public String playingWhere() {
        return playingWhere;
    }

    public long myOfflineSince() {
        return myOfflineSince;
    }

    public void setHosting(boolean joinable, String joinAddress) throws IOException, InterruptedException {
        if (signals.putHosting(joinable, joinAddress, playingWhere)) {
            return;
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("joinable", joinable);
        fields.put("joinAddress", joinAddress == null ? "" : joinAddress);
        client.upsertDocument("users/" + PlayerIdentity.localUuid(), fields);
    }

    public void setCurrentParty(String partyId) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("currentPartyId", partyId == null ? "" : partyId);
        client.upsertDocument("users/" + PlayerIdentity.localUuid(), fields);
    }

    public UserRecord getUser(UUID uuid) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("users/" + uuid);
        if (doc == null) {
            return null;
        }
        return toUserRecord(uuid, doc.fields());
    }

    public UUID lookupUuidByUsername(String username) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("usernames/" + username.toLowerCase());
        if (doc == null) {
            MojangLookup.Profile profile = MojangLookup.find(username);
            return profile == null ? null : profile.uuid();
        }
        return UUID.fromString((String) doc.fields().get("uuid"));
    }

    public MojangLookup.Profile mojangProfile(String username) throws IOException, InterruptedException {
        return MojangLookup.find(username);
    }

    private UserRecord toUserRecord(UUID uuid, Map<String, Object> fields) {
        Presence presence = fields.containsKey("presence")
                ? Presence.valueOf((String) fields.get("presence")) : Presence.OFFLINE;
        String currentPartyId = (String) fields.get("currentPartyId");
        return new UserRecord(
                uuid,
                (String) fields.getOrDefault("username", "Unknown"),
                (String) fields.get("publicKey"),
                presence,
                Boolean.TRUE.equals(fields.get("joinable")),
                (String) fields.getOrDefault("joinAddress", ""),
                fields.containsKey("lastSeen") ? ((Number) fields.get("lastSeen")).longValue() : 0L,
                (currentPartyId == null || Compat.isBlank(currentPartyId)) ? null : currentPartyId,
                (String) fields.getOrDefault("friendRequestPolicy", "EVERYONE"),
                (String) fields.getOrDefault("messagePolicy", "FRIENDS"),
                (String) fields.getOrDefault("partyInvitePolicy", "FRIENDS"),
                (String) fields.getOrDefault("gameInvitePolicy", "FRIENDS"));
    }

    public UUID checkCanRequest(String targetUsername) throws IOException, InterruptedException {
        UUID targetUuid = lookupUuidByUsername(targetUsername);
        if (targetUuid == null) {
            throw new IOException("No Minecraft player named '" + targetUsername + "'.");
        }
        UUID me = PlayerIdentity.localUuid();
        if (targetUuid.equals(me)) {
            throw new IOException("You can't friend yourself.");
        }
        if (client.getDocument("friendships/" + pairId(me, targetUuid)) != null) {
            throw new IOException("You're already friends with " + targetUsername + ".");
        }
        if (client.getDocument("friendRequests/" + me + "_" + targetUuid) != null) {
            throw new IOException("You already sent " + targetUsername + " a friend request.");
        }
        if (client.getDocument("friendRequests/" + targetUuid + "_" + me) != null) {
            throw new IOException(targetUsername + " already sent you a friend request - accept it under Friend Requests.");
        }
        return targetUuid;
    }

    public void sendFriendRequest(String targetUsername) throws IOException, InterruptedException {
        UUID targetUuid = checkCanRequest(targetUsername);
        UUID me = PlayerIdentity.localUuid();

        Map<String, Object> fields = new HashMap<>();
        fields.put("fromUuid", me.toString());
        fields.put("fromUsername", PlayerIdentity.localUsername());
        fields.put("toUuid", targetUuid.toString());
        fields.put("toUsername", targetUsername);
        fields.put("status", "PENDING");
        fields.put("createdAt", System.currentTimeMillis());
        try {
            client.upsertDocument("friendRequests/" + me + "_" + targetUuid, fields);
        } catch (IOException e) {
            if (String.valueOf(e.getMessage()).contains("(403)")) {
                throw new BlockedException(targetUuid, targetUsername);
            }
            throw e;
        }
        bumpInbox(targetUuid, "social");
    }

    public void deleteFriendRequestBetween(UUID from, UUID to) {
        try {
            client.deleteDocument("friendRequests/" + from + "_" + to);
        } catch (Exception ignored) {
        }
    }

    public List<FriendRequest> listIncomingFriendRequests() throws IOException, InterruptedException {
        List<FriendRequest> results = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "friendRequests", "toUuid",
                PlayerIdentity.localUuid().toString())) {
            results.add(toFriendRequest(doc));
        }
        return results;
    }

    public List<FriendRequest> listOutgoingFriendRequests() throws IOException, InterruptedException {
        List<FriendRequest> results = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "friendRequests", "fromUuid",
                PlayerIdentity.localUuid().toString())) {
            results.add(toFriendRequest(doc));
        }
        return results;
    }

    private FriendRequest toFriendRequest(FirebaseRestClient.FirestoreDoc doc) {
        Map<String, Object> f = doc.fields();
        Number created;
        return new FriendRequest(
                doc.id(),
                UUID.fromString((String) f.get("fromUuid")),
                (String) f.get("fromUsername"),
                UUID.fromString((String) f.get("toUuid")),
                (String) f.get("toUsername"),
                (f.get("createdAt") instanceof Number && (created = (Number) f.get("createdAt")) != null) ? created.longValue() : 0L);
    }

    public void acceptFriendRequest(FriendRequest request) throws IOException, InterruptedException {
        UUID a = request.fromUuid();
        UUID b = request.toUuid();
        String pairId = pairId(a, b);

        Map<String, Object> fields = new HashMap<>();
        fields.put("a", a.toString());
        fields.put("b", b.toString());
        fields.put("createdAt", System.currentTimeMillis());
        client.upsertDocument("friendships/" + pairId, fields);
        client.deleteDocument("friendRequests/" + request.requestId());
        bumpInbox(request.fromUuid(), "friends");
    }

    public void declineFriendRequest(FriendRequest request) throws IOException, InterruptedException {
        client.deleteDocument("friendRequests/" + request.requestId());
    }

    public void cancelFriendRequest(FriendRequest request) throws IOException, InterruptedException {
        client.deleteDocument("friendRequests/" + request.requestId());
    }

    public List<UUID> listFriends() throws IOException, InterruptedException {
        return listFriendsOf(PlayerIdentity.localUuid());
    }

    public List<UUID> listFriendsOf(UUID uuid) throws IOException, InterruptedException {
        List<UUID> friends = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "friendships", "a", uuid.toString())) {
            friends.add(UUID.fromString((String) doc.fields().get("b")));
        }
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "friendships", "b", uuid.toString())) {
            friends.add(UUID.fromString((String) doc.fields().get("a")));
        }
        return friends;
    }

    public void unfriend(UUID friendUuid) throws IOException, InterruptedException {
        client.deleteDocument("friendships/" + pairId(PlayerIdentity.localUuid(), friendUuid));
        sharedKeyCache.keySet().removeIf(key -> key.startsWith(friendUuid + ":"));
        bumpInbox(friendUuid, "friends");
    }

    private static String pairId(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "_" + b : b + "_" + a;
    }

    private static final int MAX_CIPHERTEXT_CHARS = 300_000;

    public void sendDirectMessage(UUID targetUuid, PublicKey targetPublicKey, String plaintext)
            throws IOException, InterruptedException {
        byte[] sharedKey = sharedKeyWith(targetUuid, targetPublicKey);
        CryptoBox.Sealed sealed = CryptoBox.encrypt(sharedKey, plaintext);

        JsonObject body = new JsonObject();
        body.addProperty("fromUuid", PlayerIdentity.localUuid().toString());
        body.addProperty("nonce", sealed.nonceBase64());
        body.addProperty("ciphertext", sealed.ciphertextBase64());
        body.add("createdAt", serverTime());
        if (sealed.ciphertextBase64().length() >= MAX_CIPHERTEXT_CHARS) {
            throw new IOException("That message is too large for the server to accept (" + sealed.ciphertextBase64().length()
                    + " characters of " + MAX_CIPHERTEXT_CHARS + ").");
        }
        try {
            signals.push("inbox/" + targetUuid, body.toString());
        } catch (IOException e) {
            if (String.valueOf(e.getMessage()).contains("(401)") || String.valueOf(e.getMessage()).contains("(403)")) {
                throw new BlockedException(targetUuid, null);
            }
            throw e;
        }
        bumpInbox(targetUuid, "dm");
    }

    private static JsonObject serverTime() {
        JsonObject placeholder = new JsonObject();
        placeholder.addProperty(".sv", "timestamp");
        return placeholder;
    }

    private void bumpInbox(UUID targetUuid, String kind) {
        signals.bump(targetUuid, kind);
    }

    public boolean realtimeConnected() {
        return signals.isConnected();
    }

    private final java.util.Set<String> retriedMessages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> changedKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public List<UUID> takeChangedKeys() {
        List<UUID> taken = new ArrayList<>(changedKeys);
        changedKeys.removeAll(taken);
        return taken;
    }

    public List<IncomingDirectMessage> fetchPendingDirectMessages(Map<UUID, PublicKey> knownPublicKeys)
            throws IOException, InterruptedException {
        List<IncomingDirectMessage> results = new ArrayList<>();
        String json = signals.get("inbox/" + PlayerIdentity.localUuid(), "");
        if (json == null) {
            return results;
        }
        JsonElement parsed = Json.parse(json);
        if (!parsed.isJsonObject()) {
            return results;
        }
        for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
            try {
                JsonObject f = entry.getValue().getAsJsonObject();
                UUID fromUuid = UUID.fromString(f.get("fromUuid").getAsString());
                PublicKey senderPublicKey = knownPublicKeys.get(fromUuid);
                if (senderPublicKey == null) {
                    UserRecord sender = getUser(fromUuid);
                    if (sender == null || sender.publicKeyBase64() == null) {
                        continue;
                    }
                    senderPublicKey = CryptoBox.decodePublicKey(sender.publicKeyBase64());
                }
                String plaintext;
                try {
                    plaintext = CryptoBox.decrypt(sharedKeyWith(fromUuid, senderPublicKey), f.get("nonce").getAsString(), f.get("ciphertext").getAsString());
                } catch (IllegalStateException e) {
                    if (!retriedMessages.add(entry.getKey())) {
                        continue;
                    }
                    UserRecord sender = getUser(fromUuid);
                    if (sender == null || sender.publicKeyBase64() == null) {
                        continue;
                    }
                    PublicKey latest = CryptoBox.decodePublicKey(sender.publicKeyBase64());
                    plaintext = CryptoBox.decrypt(sharedKeyWith(fromUuid, latest), f.get("nonce").getAsString(), f.get("ciphertext").getAsString());
                    knownPublicKeys.put(fromUuid, latest);
                    changedKeys.add(fromUuid);
                }
                long createdAt = f.has("createdAt") ? f.get("createdAt").getAsLong() : 0L;
                results.add(new IncomingDirectMessage(entry.getKey(), fromUuid, plaintext, createdAt));
            } catch (RuntimeException e) {
            }
        }
        results.sort((a1, b1) -> Long.compare(a1.createdAtMillis(), b1.createdAtMillis()));
        return results;
    }

    public void deleteDirectMessages(Collection<String> messageIds) throws IOException, InterruptedException {
        for (String id : messageIds) {
            signals.delete("inbox/" + PlayerIdentity.localUuid() + "/" + id);
        }
    }

    private byte[] selfWrapKey() {
        KeyPair pair = LocalKeyStore.get().identityKeyPair();
        return CryptoBox.deriveSharedKey(pair.getPrivate(), pair.getPublic());
    }

    private String partyDocSuffix(String partyId) {
        return PlayerIdentity.localUuid() + "_" + partyId;
    }

    public void backupPartyKey(String partyId, byte[] partyKey) throws IOException, InterruptedException {
        CryptoBox.Sealed sealed = CryptoBox.encrypt(selfWrapKey(), CryptoBox.encodeKey(partyKey));
        Map<String, Object> fields = new HashMap<>();
        fields.put("ownerUuid", PlayerIdentity.localUuid().toString());
        fields.put("partyId", partyId);
        fields.put("nonce", sealed.nonceBase64());
        fields.put("ciphertext", sealed.ciphertextBase64());
        client.upsertDocument("partyKeys/" + partyDocSuffix(partyId), fields);
    }

    public boolean hasPartyKeyBackup(String partyId) throws IOException, InterruptedException {
        return client.getDocument("partyKeys/" + partyDocSuffix(partyId)) != null;
    }

    public byte[] fetchPartyKeyBackup(String partyId) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("partyKeys/" + partyDocSuffix(partyId));
        if (doc == null) {
            return null;
        }
        try {
            String keyBase64 = CryptoBox.decrypt(selfWrapKey(), (String) doc.fields().get("nonce"),
                    (String) doc.fields().get("ciphertext"));
            return CryptoBox.decodeKey(keyBase64);
        } catch (Exception e) {
            return null;
        }
    }

    public void deletePartyKeyBackup(String partyId) throws IOException, InterruptedException {
        client.deleteDocument("partyKeys/" + partyDocSuffix(partyId));
    }

    public long partyReadMarker(String partyId) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("partyReadMarkers/" + partyDocSuffix(partyId));
        if (doc == null) {
            return -1L;
        }
        Object value = doc.fields().get("lastReadAt");
        Number number;
        return (value instanceof Number && (number = (Number) value) != null) ? number.longValue() : -1L;
    }

    public void savePartyReadMarker(String partyId, long lastReadAtMillis) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("ownerUuid", PlayerIdentity.localUuid().toString());
        fields.put("partyId", partyId);
        fields.put("lastReadAt", lastReadAtMillis);
        client.upsertDocument("partyReadMarkers/" + partyDocSuffix(partyId), fields);
    }

    public void deletePartyReadMarker(String partyId) throws IOException, InterruptedException {
        client.deleteDocument("partyReadMarkers/" + partyDocSuffix(partyId));
    }

    public List<FirebaseRestClient.FirestoreDoc> listSkinLibraryDocs() throws IOException, InterruptedException {
        return client.queryEquals(null, "skinLibrary", "ownerUuid", PlayerIdentity.localUuid().toString());
    }

    public String addSkinLibraryDoc(String name, String variant, String pngBase64, String mojangUrl)
            throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        if (mojangUrl != null && !Compat.isBlank(mojangUrl)) {
            fields.put("mojangUrl", mojangUrl);
        }
        fields.put("ownerUuid", PlayerIdentity.localUuid().toString());
        fields.put("name", name);
        fields.put("variant", variant);
        fields.put("png", pngBase64);
        fields.put("createdAt", System.currentTimeMillis());
        return client.createDocument("skinLibrary", fields);
    }

    public void updateSkinLibraryDoc(String id, Map<String, Object> changes) throws IOException, InterruptedException {
        client.upsertDocument("skinLibrary/" + id, changes);
    }

    public void deleteSkinLibraryDoc(String id) throws IOException, InterruptedException {
        client.deleteDocument("skinLibrary/" + id);
    }

    private void adoptOrPublishAccountKey(UUID myUuid) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc keyDoc = client.getDocument("accountKeys/" + myUuid);
        if (keyDoc == null) {
            KeyPair install = LocalKeyStore.get().installIdentityKeyPair();
            String installPublic = CryptoBox.encodePublicKey(install.getPublic());

            Map<String, Object> fields = new HashMap<>();
            fields.put("privateKey", Base64.getEncoder().encodeToString(install.getPrivate().getEncoded()));
            fields.put("publicKey", installPublic);
            try {
                client.upsertDocument("accountKeys/" + myUuid, fields);
            } catch (IOException e) {
            }
            keyDoc = client.getDocument("accountKeys/" + myUuid);
            if (keyDoc == null) {
                throw new IOException("Could not create or read this account's key");
            }
        }
        String privateKey = (String) keyDoc.fields().get("privateKey");
        String publicKey = (String) keyDoc.fields().get("publicKey");
        if (privateKey == null || publicKey == null) {
            throw new IOException("This account's stored key is incomplete");
        }
        LocalKeyStore.get().saveAccountIdentity(privateKey, publicKey);
        sharedKeyCache.clear();
    }

    private byte[] sharedKeyWith(UUID peerUuid, PublicKey peerPublicKey) {
        return sharedKeyCache.computeIfAbsent(peerUuid + ":" + CryptoBox.encodePublicKey(peerPublicKey), unused -> {
            PrivateKey myPrivateKey = LocalKeyStore.get().identityKeyPair().getPrivate();
            return CryptoBox.deriveSharedKey(myPrivateKey, peerPublicKey);
        });
    }

    public void sendGameInvite(UUID targetUuid, String targetUsername, PublicKey targetPublicKey, String joinAddress)
            throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        for (FirebaseRestClient.FirestoreDoc existing : client.queryEquals(null, "gameInvites", "fromUuid", PlayerIdentity.localUuid().toString())) {
            Number n;
            long created = (existing.fields().get("createdAt") instanceof Number && (n = (Number) existing.fields().get("createdAt")) != null) ? n.longValue() : 0L;
            if (targetUuid.toString().equals(existing.fields().get("toUuid")) && now - created < 600_000L) {
                throw new IOException("You already invited " + targetUsername + " - they haven't seen it yet.");
            }
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("fromUuid", PlayerIdentity.localUuid().toString());
        fields.put("fromUsername", PlayerIdentity.localUsername());
        fields.put("toUuid", targetUuid.toString());
        if (targetPublicKey != null && joinAddress != null && !Compat.isBlank(joinAddress)) {
            CryptoBox.Sealed sealed = CryptoBox.encrypt(sharedKeyWith(targetUuid, targetPublicKey), joinAddress);
            fields.put("nonce", sealed.nonceBase64());
            fields.put("ciphertext", sealed.ciphertextBase64());
        }
        fields.put("createdAt", System.currentTimeMillis());
        client.createDocument("gameInvites", fields);
        bumpInbox(targetUuid, "social");
    }

    public List<GameInvite> pollIncomingGameInvites(Map<UUID, PublicKey> knownPublicKeys) throws IOException, InterruptedException {
        List<GameInvite> results = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "gameInvites", "toUuid",
                PlayerIdentity.localUuid().toString())) {
            Map<String, Object> f = doc.fields();
            UUID from = UUID.fromString((String) f.get("fromUuid"));
            String address = null;
            String ciphertext;
            String nonce;
            if ((f.get("ciphertext") instanceof String && (ciphertext = (String) f.get("ciphertext")) != null) && (f.get("nonce") instanceof String && (nonce = (String) f.get("nonce")) != null)) {
                try {
                    PublicKey senderKey = knownPublicKeys.get(from);
                    if (senderKey == null) {
                        UserRecord sender = getUser(from);
                        senderKey = sender != null && sender.publicKeyBase64() != null
                                ? CryptoBox.decodePublicKey(sender.publicKeyBase64()) : null;
                    }
                    if (senderKey != null) {
                        address = CryptoBox.decrypt(sharedKeyWith(from, senderKey), nonce, ciphertext);
                    }
                } catch (RuntimeException e) {
                }
            }
            results.add(new GameInvite(doc.id(), from, (String) f.get("fromUsername"), PlayerIdentity.localUuid(), address));
            client.deleteDocument("gameInvites/" + doc.id());
        }
        return results;
    }

    public String getUserSettingsJson() throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("userSettings/" + PlayerIdentity.localUuid());
        String json;
        return doc != null && (doc.fields().get("json") instanceof String && (json = (String) doc.fields().get("json")) != null) ? json : null;
    }

    public void saveUserSettingsJson(String json) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("ownerUuid", PlayerIdentity.localUuid().toString());
        fields.put("json", json);
        client.upsertDocument("userSettings/" + PlayerIdentity.localUuid(), fields);
    }

    public void publishPolicies(String friendRequests, String messages, String partyInvites, String gameInvites)
            throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("friendRequestPolicy", friendRequests);
        fields.put("messagePolicy", messages);
        fields.put("partyInvitePolicy", partyInvites);
        fields.put("gameInvitePolicy", gameInvites);
        client.upsertDocument("users/" + PlayerIdentity.localUuid(), fields);
    }

    public UserRecord lookupUserByUsername(String username) throws IOException, InterruptedException {
        UUID uuid = lookupUuidByUsername(username);
        return uuid == null ? null : getUser(uuid);
    }

    public static final long PARTY_COOLDOWN_MILLIS = 48L * 60 * 60 * 1000;

    public long partyCooldownRemainingMillis() throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("partyCooldowns/" + PlayerIdentity.localUuid());
        Number joinedAt;
        if (doc == null || !((doc.fields().get("joinedAt") instanceof Number && (joinedAt = (Number) doc.fields().get("joinedAt")) != null))) {
            return 0L;
        }
        return Math.max(0L, joinedAt.longValue() + PARTY_COOLDOWN_MILLIS - System.currentTimeMillis());
    }

    public static String describeWait(long millis) {
        long minutes = Math.max(1L, (millis + 59_999L) / 60_000L);
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours <= 0) {
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return hours + (hours == 1 ? " hour" : " hours") + (rest > 0 ? " " + rest + (rest == 1 ? " minute" : " minutes") : "");
    }

    private void stampPartyCooldown() throws IOException, InterruptedException {
        try {
            client.upsertWithServerTime("partyCooldowns/" + PlayerIdentity.localUuid(), "joinedAt", new HashMap<>());
        } catch (IOException e) {
            if (String.valueOf(e.getMessage()).contains("(403)")) {
                long remaining = partyCooldownRemainingMillis();
                throw new IOException("Parental controls are on, so you can't join another guild until 48 hours after you joined your last one"
                        + (remaining > 0 ? " (in about " + describeWait(remaining) + ")" : "") + ". Group chats have no wait.");
            }
            throw e;
        }
    }

    public String createParty() throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        byte[] partyKey = CryptoBox.randomAesKey();

        Map<String, Object> fields = new HashMap<>();
        List<Object> members = new ArrayList<>();
        members.add(me.toString());
        fields.put("members", members);
        fields.put("admins", new ArrayList<Object>());
        fields.put("kind", PartyKind.PARTY.name());
        fields.put("name", "");
        fields.put("icon", "");
        fields.put("color", 0);
        fields.put("inviteMode", InviteMode.LEADER_ONLY.name());
        fields.put("createdAt", System.currentTimeMillis());
        String partyId = client.createDocument("parties", fields);

        partyKeyCache.put(partyId, partyKey);
        LocalKeyStore.get().savePartyKey(partyId, CryptoBox.encodeKey(partyKey));
        try {
            backupPartyKey(partyId, partyKey);
        } catch (Exception ignored) {
        }
        setCurrentParty(partyId);
        return partyId;
    }

    public String createGroup(String name) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        byte[] groupKey = CryptoBox.randomAesKey();
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.length() > 30) {
            cleanName = cleanName.substring(0, 30);
        }

        Map<String, Object> fields = new HashMap<>();
        List<Object> members = new ArrayList<>();
        members.add(me.toString());
        fields.put("members", members);
        fields.put("admins", new ArrayList<Object>());
        fields.put("kind", PartyKind.GROUP.name());
        fields.put("name", cleanName);
        fields.put("inviteMode", InviteMode.ANYONE.name());
        fields.put("createdAt", System.currentTimeMillis());
        String groupId = client.createDocument("parties", fields);

        partyKeyCache.put(groupId, groupKey);
        LocalKeyStore.get().savePartyKey(groupId, CryptoBox.encodeKey(groupKey));
        try {
            backupPartyKey(groupId, groupKey);
        } catch (Exception ignored) {
        }
        return groupId;
    }

    public List<PartyInfo> listMyGroups() throws IOException, InterruptedException {
        List<PartyInfo> groups = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryArrayContains(null, "parties", "members",
                PlayerIdentity.localUuid().toString())) {
            try {
                PartyInfo info = toPartyInfo(doc);
                if (info.isGroup()) {
                    groups.add(info);
                }
            } catch (RuntimeException ignored) {
            }
        }
        return groups;
    }

    private void addSelfToMembers(String partyId) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        for (int attempt = 0; attempt < 3; attempt++) {
            PartyInfo party = getParty(partyId);
            if (party == null) {
                throw new IOException("That guild no longer exists.");
            }
            if (party.members().contains(me)) {
                return;
            }
            List<Object> members = new ArrayList<>();
            for (UUID m : party.members()) {
                members.add(m.toString());
            }
            members.add(me.toString());
            Map<String, Object> fields = new HashMap<>();
            fields.put("members", members);
            try {
                client.upsertDocument("parties/" + partyId, fields);
                return;
            } catch (IOException e) {
                if (!String.valueOf(e.getMessage()).contains("(403)")) {
                    throw e;
                }
            }
        }
        throw new IOException("Couldn't join - you may not be allowed to, or it just changed. Try again.");
    }

    public void restorePartyKey(String partyId, byte[] key) {
        partyKeyCache.put(partyId, key);
    }

    public PartyInfo getParty(String partyId) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("parties/" + partyId);
        if (doc == null) {
            return null;
        }
        return toPartyInfo(doc);
    }

    private static List<UUID> uuidList(Object raw) {
        List<UUID> result = new ArrayList<>();
        List<?> list;
        if ((raw instanceof List<?> && (list = (List<?>) raw) != null)) {
            for (Object item : list) {
                try {
                    result.add(UUID.fromString(String.valueOf(item)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return result;
    }

    private PartyInfo toPartyInfo(FirebaseRestClient.FirestoreDoc doc) {
        Map<String, Object> f = doc.fields();
        List<UUID> members = uuidList(f.get("members"));
        List<UUID> admins = new ArrayList<>(uuidList(f.get("admins")));
        admins.retainAll(members);
        PartyKind kind = "GROUP".equals(f.get("kind")) ? PartyKind.GROUP : PartyKind.PARTY;
        String text;
        String name = (f.get("name") instanceof String && (text = (String) f.get("name")) != null) ? text : "";
        InviteMode inviteMode = InviteMode.ANYONE;
        String mode;
        if ((f.get("inviteMode") instanceof String && (mode = (String) f.get("inviteMode")) != null)) {
            try {
                inviteMode = InviteMode.valueOf(mode);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String text2;
        String icon = (f.get("icon") instanceof String && (text2 = (String) f.get("icon")) != null) ? text2 : "";
        Number n;
        int color = (f.get("color") instanceof Number && (n = (Number) f.get("color")) != null) ? n.intValue() : 0;
        return new PartyInfo(doc.id(), members, inviteMode, kind, admins, name, icon, color)
                .withoutParentPermission(uuidList(f.get("noParentAdmins")));
    }

    public void updateInviteMode(String partyId, InviteMode inviteMode) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("inviteMode", inviteMode.name());
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void updatePartyLook(String partyId, String icon, int color) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("icon", icon == null ? "" : icon.trim().length() > 4 ? icon.trim().substring(0, 4) : icon.trim());
        fields.put("color", Math.max(0, Math.min(15, color)));
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void renameGroup(String groupId, String name) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("name", name == null ? "" : name.trim().length() > 30 ? name.trim().substring(0, 30) : name.trim());
        client.upsertDocument("parties/" + groupId, fields);
    }

    public void inviteToParty(PartyInfo party, UUID targetUuid, PublicKey targetPublicKey)
            throws IOException, InterruptedException {
        createPartyInviteDoc(party, targetUuid, targetPublicKey, false);
    }

    private void createPartyInviteDoc(PartyInfo party, UUID targetUuid, PublicKey targetPublicKey, boolean autoAccept)
            throws IOException, InterruptedException {
        String partyId = party.partyId();
        byte[] partyKey = partyKeyCache.get(partyId);
        if (partyKey == null) {
            throw new IOException("You don't have the key cached locally - rejoin first.");
        }

        byte[] wrappingKey = sharedKeyWith(targetUuid, targetPublicKey);
        CryptoBox.Sealed wrapped = CryptoBox.encrypt(wrappingKey, CryptoBox.encodeKey(partyKey));

        Map<String, Object> fields = new HashMap<>();
        fields.put("partyId", partyId);
        fields.put("fromUuid", PlayerIdentity.localUuid().toString());
        fields.put("fromUsername", PlayerIdentity.localUsername());
        fields.put("toUuid", targetUuid.toString());
        fields.put("wrappedKeyNonce", wrapped.nonceBase64());
        fields.put("wrappedKeyCiphertext", wrapped.ciphertextBase64());
        fields.put("autoAccept", autoAccept);
        fields.put("kind", party.kind().name());
        fields.put("partyName", party.name() == null ? "" : party.name());
        fields.put("createdAt", System.currentTimeMillis());
        try {
            client.upsertDocument("partyInvites/" + partyId + "_" + targetUuid, fields);
        } catch (IOException e) {
            if (String.valueOf(e.getMessage()).contains("(403)")) {
                throw new BlockedException(targetUuid, null);
            }
            throw e;
        }
        bumpInbox(targetUuid, "social");
    }

    public List<PartyInvite> listIncomingPartyInvites() throws IOException, InterruptedException {
        List<PartyInvite> results = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "partyInvites", "toUuid",
                PlayerIdentity.localUuid().toString())) {
            Map<String, Object> f = doc.fields();
            try {
                String text;
                results.add(new PartyInvite(
                        doc.id(),
                        (String) f.get("partyId"),
                        UUID.fromString((String) f.get("fromUuid")),
                        (String) f.get("fromUsername"),
                        PlayerIdentity.localUuid(),
                        (String) f.get("wrappedKeyNonce"),
                        (String) f.get("wrappedKeyCiphertext"),
                        Boolean.TRUE.equals(f.get("autoAccept")),
                        "GROUP".equals(f.get("kind")) ? PartyKind.GROUP : PartyKind.PARTY,
                        (f.get("partyName") instanceof String && (text = (String) f.get("partyName")) != null) ? text : ""));
            } catch (RuntimeException ignored) {
            }
        }
        return results;
    }

    public void acceptPartyInvite(PartyInvite invite, PublicKey inviterPublicKey) throws IOException, InterruptedException {
        byte[] wrappingKey = sharedKeyWith(invite.fromUuid(), inviterPublicKey);
        String partyKeyBase64 = CryptoBox.decrypt(wrappingKey, invite.wrappedKeyNonceBase64(), invite.wrappedKeyCiphertextBase64());

        PartyInfo party = getParty(invite.partyId());
        if (party == null) {
            client.deleteDocument("partyInvites/" + invite.inviteId());
            throw new IOException("That " + (invite.isGroup() ? "group chat" : "party") + " no longer exists.");
        }
        UUID me = PlayerIdentity.localUuid();
        if (!party.members().contains(me)) {
            if (!party.isGroup()) {
                stampPartyCooldown();
            }
            addSelfToMembers(invite.partyId());
        }
        partyKeyCache.put(invite.partyId(), CryptoBox.decodeKey(partyKeyBase64));
        LocalKeyStore.get().savePartyKey(invite.partyId(), partyKeyBase64);
        try {
            backupPartyKey(invite.partyId(), CryptoBox.decodeKey(partyKeyBase64));
        } catch (Exception ignored) {
        }
        client.deleteDocument("partyInvites/" + invite.inviteId());
        if (!party.isGroup()) {
            setCurrentParty(invite.partyId());
        }
    }

    public void declinePartyInvite(PartyInvite invite) throws IOException, InterruptedException {
        client.deleteDocument("partyInvites/" + invite.inviteId());
    }

    private static List<Object> asStrings(List<UUID> uuids) {
        List<Object> out = new ArrayList<>();
        for (UUID uuid : uuids) {
            out.add(uuid.toString());
        }
        return out;
    }

    public void leaveParty(String partyId) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        PartyInfo party = getParty(partyId);
        if (party != null && party.members().contains(me)) {
            List<UUID> remaining = new ArrayList<>(party.members());
            remaining.remove(me);
            List<UUID> admins = new ArrayList<>(party.admins());
            admins.remove(me);
            if (remaining.isEmpty()) {
                deletePartyMessages(partyId);
                client.deleteDocument("parties/" + partyId);
            } else {
                if (me.equals(party.leaderUuid())) {
                    UUID successor = remaining.get(0);
                    for (UUID member : remaining) {
                        if (admins.contains(member)) {
                            successor = member;
                            break;
                        }
                    }
                    liftControlsQuietly(party, successor);
                    remaining.remove(successor);
                    remaining.add(0, successor);
                    admins.remove(successor);
                }
                Map<String, Object> fields = new HashMap<>();
                fields.put("members", asStrings(remaining));
                fields.put("admins", asStrings(admins));
                client.upsertDocument("parties/" + partyId, fields);
            }
        }
        if (party == null || !party.isGroup()) {
            setCurrentParty(null);
        }
        partyKeyCache.remove(partyId);
    }

    public void kickFromParty(String partyId, UUID targetUuid) throws IOException, InterruptedException {
        PartyInfo party = getParty(partyId);
        if (party == null || !party.members().contains(targetUuid)) {
            return;
        }
        liftControlsQuietly(party, targetUuid);
        List<UUID> remaining = new ArrayList<>(party.members());
        remaining.remove(targetUuid);
        List<UUID> admins = new ArrayList<>(party.admins());
        admins.remove(targetUuid);
        Map<String, Object> fields = new HashMap<>();
        fields.put("members", asStrings(remaining));
        fields.put("admins", asStrings(admins));
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void promoteToAdmin(String partyId, UUID targetUuid) throws IOException, InterruptedException {
        PartyInfo party = getParty(partyId);
        if (party == null || party.isGroup() || !party.isOrdinaryMember(targetUuid)) {
            throw new IOException("That player can't be made an admin.");
        }
        liftControlsQuietly(party, targetUuid);
        List<UUID> admins = new ArrayList<>(party.admins());
        admins.add(targetUuid);
        List<UUID> noParent = new ArrayList<>(party.noParent());
        noParent.remove(targetUuid);
        Map<String, Object> fields = new HashMap<>();
        fields.put("admins", asStrings(admins));
        fields.put("noParentAdmins", asStrings(noParent));
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void setParentPermission(String partyId, UUID admin, boolean allowed) throws IOException, InterruptedException {
        PartyInfo party = getParty(partyId);
        if (party == null || !party.isAdmin(admin)) {
            throw new IOException("That player isn't an admin.");
        }
        List<UUID> noParent = new ArrayList<>(party.noParent());
        noParent.remove(admin);
        if (!allowed) {
            noParent.add(admin);
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("noParentAdmins", asStrings(noParent));
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void demoteAdmin(String partyId, UUID targetUuid) throws IOException, InterruptedException {
        PartyInfo party = getParty(partyId);
        if (party == null) {
            return;
        }
        List<UUID> admins = new ArrayList<>(party.admins());
        admins.remove(targetUuid);
        Map<String, Object> fields = new HashMap<>();
        fields.put("admins", asStrings(admins));
        client.upsertDocument("parties/" + partyId, fields);
    }

    public void transferLeadership(String partyId, UUID newLeader) throws IOException, InterruptedException {
        PartyInfo party = getParty(partyId);
        if (party == null || !party.members().contains(newLeader)) {
            throw new IOException("That player isn't in there any more.");
        }
        liftControlsQuietly(party, newLeader);
        List<Object> members = new ArrayList<>();
        members.add(newLeader.toString());
        for (UUID member : party.members()) {
            if (!member.equals(newLeader)) {
                members.add(member.toString());
            }
        }
        List<UUID> admins = new ArrayList<>(party.admins());
        admins.remove(newLeader);
        Map<String, Object> fields = new HashMap<>();
        fields.put("members", members);
        fields.put("admins", asStrings(admins));
        client.upsertDocument("parties/" + partyId, fields);
    }

    private void liftControlsQuietly(PartyInfo party, UUID target) {
        if (party.isGroup()) {
            return;
        }
        try {
            FirebaseRestClient.FirestoreDoc doc = client.getDocument("parentalControls/" + target);
            if (doc != null && party.partyId().equals(doc.fields().get("partyId"))) {
                client.deleteDocument("parentalControls/" + target);
            }
        } catch (Exception ignored) {
        }
    }

    public String sendPartyMessage(String partyId, String plaintext) throws IOException, InterruptedException {
        byte[] partyKey = partyKeyCache.get(partyId);
        if (partyKey == null) {
            throw new IOException("You don't have this chat's key cached - rejoin first.");
        }
        CryptoBox.Sealed sealed = CryptoBox.encrypt(partyKey, plaintext);
        if (sealed.ciphertextBase64().length() >= MAX_CIPHERTEXT_CHARS) {
            throw new IOException("That message is too large for the server to accept (" + sealed.ciphertextBase64().length()
                    + " characters of " + MAX_CIPHERTEXT_CHARS + ").");
        }

        JsonObject body = new JsonObject();
        body.addProperty("fromUuid", PlayerIdentity.localUuid().toString());
        body.addProperty("nonce", sealed.nonceBase64());
        body.addProperty("ciphertext", sealed.ciphertextBase64());
        body.add("createdAt", serverTime());
        return signals.push("partyChat/" + partyId, body.toString());
    }

    public void deleteMyPartyMessages(String partyId) {
        try {
            String me = PlayerIdentity.localUuid().toString();
            String json = signals.get("partyChat/" + partyId, "orderBy=%22fromUuid%22&equalTo=%22" + me + "%22");
            if (json != null) {
                JsonElement parsed = Json.parse(json);
                if (parsed.isJsonObject()) {
                    for (String id : Json.keys(parsed.getAsJsonObject())) {
                        signals.delete("partyChat/" + partyId + "/" + id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void deleteRequestsAndInvites() {
        String me = PlayerIdentity.localUuid().toString();
        String[][] queries = {
                {"friendRequests", "fromUuid"}, {"friendRequests", "toUuid"},
                {"partyInvites", "toUuid"}, {"partyInvites", "fromUuid"},
                {"gameInvites", "toUuid"}, {"gameInvites", "fromUuid"},
        };
        try {
            signals.delete("inbox/" + me);
        } catch (Exception ignored) {
        }
        for (String[] query : queries) {
            try {
                for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, query[0], query[1], me)) {
                    try {
                        client.deleteDocument(query[0] + "/" + doc.id());
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void deletePartyMessages(String partyId) {
        deleteMyPartyMessages(partyId);
    }

    public List<IncomingPartyMessage> pollPartyMessagesSince(String partyId, long sinceMillis)
            throws IOException, InterruptedException {
        byte[] partyKey = partyKeyCache.get(partyId);
        if (partyKey == null) {
            return Compat.listOf();
        }
        List<IncomingPartyMessage> results = new ArrayList<>();
        String json = signals.get("partyChat/" + partyId, "orderBy=%22createdAt%22&startAt=" + Math.max(0L, sinceMillis));
        if (json == null) {
            return results;
        }
        JsonElement parsed = Json.parse(json);
        if (!parsed.isJsonObject()) {
            return results;
        }
        for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
            try {
                JsonObject f = entry.getValue().getAsJsonObject();
                long createdAt = f.has("createdAt") ? f.get("createdAt").getAsLong() : 0L;
                UUID fromUuid = UUID.fromString(f.get("fromUuid").getAsString());
                String plaintext = CryptoBox.decrypt(partyKey, f.get("nonce").getAsString(), f.get("ciphertext").getAsString());
                results.add(new IncomingPartyMessage(entry.getKey(), partyId, fromUuid, plaintext, createdAt));
            } catch (RuntimeException e) {
            }
        }
        results.sort((x, y) -> Long.compare(x.createdAtMillis(), y.createdAtMillis()));
        return results;
    }

    public static final class ArchivedLine {
        private final String conv;
        private final String lineId;
        private final long updatedAt;
        private final boolean deleted;
        private final String json;

        public ArchivedLine(String conv, String lineId, long updatedAt, boolean deleted, String json) {
            this.conv = conv;
            this.lineId = lineId;
            this.updatedAt = updatedAt;
            this.deleted = deleted;
            this.json = json;
        }

        public String conv() { return conv; }

        public String lineId() { return lineId; }

        public long updatedAt() { return updatedAt; }

        public boolean deleted() { return deleted; }

        public String json() { return json; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ArchivedLine)) return false;
            ArchivedLine that = (ArchivedLine) o;
            return java.util.Objects.equals(conv, that.conv) && java.util.Objects.equals(lineId, that.lineId) && updatedAt == that.updatedAt && deleted == that.deleted && java.util.Objects.equals(json, that.json);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { conv, lineId, updatedAt, deleted, json });
        }

        @Override
        public String toString() {
            return "ArchivedLine[" + "conv=" + conv + ", " + "lineId=" + lineId + ", " + "updatedAt=" + updatedAt + ", " + "deleted=" + deleted + ", " + "json=" + json + "]";
        }
    }

    public void putCape(String base64) throws IOException, InterruptedException {
        String path = "capes/" + PlayerIdentity.localUuid();
        if (base64 == null) {
            signals.delete(path);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("png", base64);
        signals.put(path, body.toString());
    }

    public String getCape(UUID uuid) throws IOException, InterruptedException {
        String json = signals.get("capes/" + uuid + "/png", "");
        if (json == null || json.trim().equals("null")) {
            return null;
        }
        return new JsonParser().parse(json).getAsString();
    }

    public String capeLibrary() throws IOException, InterruptedException {
        return signals.get("capelibrary/" + PlayerIdentity.localUuid(), "");
    }

    public void putLibraryCape(String id, String json) throws IOException, InterruptedException {
        String path = "capelibrary/" + PlayerIdentity.localUuid() + "/" + id;
        if (json == null) {
            signals.delete(path);
        } else {
            signals.put(path, json);
        }
    }

    private String archiveRoot() {
        return "archive/" + PlayerIdentity.localUuid();
    }

    private static String archiveDocId(String conv, String lineId) {
        return (conv + "_" + lineId).replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private void archiveWrite(String path, JsonObject body) throws IOException, InterruptedException {
        signals.put(path, body.toString());
    }

    public void archivePutLine(String conv, String lineId, String json) throws IOException, InterruptedException {
        CryptoBox.Sealed sealed = CryptoBox.encrypt(selfWrapKey(), json);
        JsonObject f = new JsonObject();
        f.addProperty("conv", conv);
        f.addProperty("lineId", lineId);
        f.addProperty("deleted", false);
        f.addProperty("nonce", sealed.nonceBase64());
        f.addProperty("ciphertext", sealed.ciphertextBase64());
        f.add("updatedAt", serverTime());
        archiveWrite(archiveRoot() + "/lines/" + archiveDocId(conv, lineId), f);
        signals.bump(PlayerIdentity.localUuid(), "archive");
    }

    public void archiveRemoveLine(String conv, String lineId) throws IOException, InterruptedException {
        JsonObject f = new JsonObject();
        f.addProperty("conv", conv);
        f.addProperty("lineId", lineId);
        f.addProperty("deleted", true);
        f.addProperty("nonce", "");
        f.addProperty("ciphertext", "");
        f.add("updatedAt", serverTime());
        archiveWrite(archiveRoot() + "/lines/" + archiveDocId(conv, lineId), f);
        signals.bump(PlayerIdentity.localUuid(), "archive");
    }

    public List<ArchivedLine> archiveFetchSince(long sinceMillis) throws IOException, InterruptedException {
        List<ArchivedLine> results = new ArrayList<>();
        byte[] key = selfWrapKey();
        String json = signals.get(archiveRoot() + "/lines", "orderBy=%22updatedAt%22&startAt=" + Math.max(0L, sinceMillis));
        if (json == null) {
            return results;
        }
        JsonElement parsed = Json.parse(json);
        if (!parsed.isJsonObject()) {
            return results;
        }
        for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
            try {
                JsonObject f = entry.getValue().getAsJsonObject();
                String conv = f.get("conv").getAsString();
                String lineId = f.get("lineId").getAsString();
                long updatedAt = f.has("updatedAt") ? f.get("updatedAt").getAsLong() : 0L;
                boolean deleted = f.has("deleted") && f.get("deleted").getAsBoolean();
                String text = deleted ? null : CryptoBox.decrypt(key, f.get("nonce").getAsString(), f.get("ciphertext").getAsString());
                results.add(new ArchivedLine(conv, lineId, updatedAt, deleted, text));
            } catch (RuntimeException e) {
            }
        }
        results.sort((a1, b1) -> Long.compare(a1.updatedAt(), b1.updatedAt()));
        return results;
    }

    public void archiveDeleteEverything() throws IOException, InterruptedException {
        signals.delete(archiveRoot());
    }

    public void archivePutClearNote() throws IOException, InterruptedException {
        JsonObject f = new JsonObject();
        f.addProperty("conv", "*");
        f.addProperty("lineId", "cleared");
        f.addProperty("deleted", true);
        f.addProperty("nonce", "");
        f.addProperty("ciphertext", "");
        f.add("updatedAt", serverTime());
        archiveWrite(archiveRoot() + "/lines/_cleared", f);
        signals.bump(PlayerIdentity.localUuid(), "archive");
    }

    public static final String PARTY_KEY = "_party";

    public Map<String, String> getParentalLocks(UUID uuid) throws IOException, InterruptedException {
        Map<String, String> result = new HashMap<>();
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("parentalControls/" + uuid);
        Map<?, ?> map;
        if (doc != null && (doc.fields().get("locks") instanceof Map<?, ?> && (map = (Map<?, ?>) doc.fields().get("locks")) != null)) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
            String partyId;
            if (!result.isEmpty() && (doc.fields().get("partyId") instanceof String && (partyId = (String) doc.fields().get("partyId")) != null)) {
                result.put(PARTY_KEY, partyId);
            }
            Number leftAt;
            if (!result.isEmpty() && (doc.fields().get("leftAt") instanceof Number && (leftAt = (Number) doc.fields().get("leftAt")) != null)) {
                result.put(LEFT_AT_KEY, String.valueOf(leftAt.longValue()));
            }
        }
        return result;
    }

    public static final String LEFT_AT_KEY = "_leftAt";

    public void markControlsLeft() throws IOException, InterruptedException {
        client.upsertWithServerTime("parentalControls/" + PlayerIdentity.localUuid(), "leftAt", new HashMap<>());
    }

    public boolean removeOwnControlsIfAllowed() throws IOException, InterruptedException {
        client.deleteDocument("parentalControls/" + PlayerIdentity.localUuid());
        return client.getDocument("parentalControls/" + PlayerIdentity.localUuid()) == null;
    }

    public void setParentalLocks(UUID target, Map<String, String> locks, String partyId) throws IOException, InterruptedException {
        Map<String, Object> clean = new HashMap<>();
        for (Map.Entry<String, String> entry : locks.entrySet()) {
            if (!PARTY_KEY.equals(entry.getKey()) && !LEFT_AT_KEY.equals(entry.getKey())) {
                clean.put(entry.getKey(), entry.getValue());
            }
        }
        if (clean.isEmpty()) {
            client.deleteDocument("parentalControls/" + target);
            return;
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("locks", clean);
        fields.put("partyId", partyId);
        fields.put("setBy", PlayerIdentity.localUuid().toString());
        fields.put("updatedAt", System.currentTimeMillis());
        client.upsertDocument("parentalControls/" + target, fields);
    }

    public List<UUID> listControlledInParty(String partyId) throws IOException, InterruptedException {
        List<UUID> result = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "parentalControls", "partyId", partyId)) {
            try {
                result.add(UUID.fromString(doc.id()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return result;
    }

    public static final class Approval {
        private final String id;
        private final UUID child;
        private final String childName;
        private final UUID other;
        private final String otherName;
        private final String status;
        private final String partyId;
        private final String type;

        public Approval(String id, UUID child, String childName, UUID other, String otherName, String status, String partyId, String type) {
            this.type = type;
            this.id = id;
            this.child = child;
            this.childName = childName;
            this.other = other;
            this.otherName = otherName;
            this.status = status;
            this.partyId = partyId;
        }

        public String id() { return id; }

        public UUID child() { return child; }

        public String childName() { return childName; }

        public UUID other() { return other; }

        public String otherName() { return otherName; }

        public String status() { return status; }

        public String partyId() { return partyId; }

        public String type() { return type; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Approval)) return false;
            Approval that = (Approval) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(child, that.child) && java.util.Objects.equals(childName, that.childName) && java.util.Objects.equals(other, that.other) && java.util.Objects.equals(otherName, that.otherName) && java.util.Objects.equals(status, that.status) && java.util.Objects.equals(partyId, that.partyId);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, child, childName, other, otherName, status, partyId });
        }

        @Override
        public String toString() {
            return "Approval[" + "id=" + id + ", " + "child=" + child + ", " + "childName=" + childName + ", " + "other=" + other + ", " + "otherName=" + otherName + ", " + "status=" + status + ", " + "partyId=" + partyId + "]";
        }
    }

    private Approval toApproval(FirebaseRestClient.FirestoreDoc doc) {
        try {
            Map<String, Object> f = doc.fields();
            String party;
            return new Approval(doc.id(), UUID.fromString((String) f.get("childUuid")), String.valueOf(f.get("childName")),
                    UUID.fromString((String) f.get("otherUuid")), String.valueOf(f.get("otherName")), String.valueOf(f.get("status")),
                    (f.get("partyId") instanceof String && (party = (String) f.get("partyId")) != null) ? party : "",
                    "send".equals(f.get("type")) ? "send" : "accept");
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void requestApproval(UUID other, String otherName, String partyId, String type) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        Map<String, Object> fields = new HashMap<>();
        fields.put("childUuid", me.toString());
        fields.put("childName", PlayerIdentity.localUsername());
        fields.put("otherUuid", other.toString());
        fields.put("otherName", otherName);
        fields.put("partyId", partyId);
        fields.put("status", "pending");
        fields.put("type", type);
        fields.put("createdAt", System.currentTimeMillis());
        client.upsertDocument("parentalApprovals/" + me + "_" + other, fields);
    }

    public Approval getApproval(UUID other) throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("parentalApprovals/" + PlayerIdentity.localUuid() + "_" + other);
        return doc == null ? null : toApproval(doc);
    }

    public void deleteApproval(String id) throws IOException, InterruptedException {
        client.deleteDocument("parentalApprovals/" + id);
    }

    public List<Approval> myAnsweredApprovals() throws IOException, InterruptedException {
        List<Approval> result = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "parentalApprovals", "childUuid", PlayerIdentity.localUuid().toString())) {
            Approval approval = toApproval(doc);
            if (approval != null && !"pending".equals(approval.status())) {
                result.add(approval);
            }
        }
        return result;
    }

    public List<Approval> pendingApprovals(String partyId) throws IOException, InterruptedException {
        List<Approval> result = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "parentalApprovals", "partyId", partyId)) {
            Approval approval = toApproval(doc);
            if (approval != null && "pending".equals(approval.status())) {
                result.add(approval);
            }
        }
        return result;
    }

    public void answerApproval(String id, boolean approved) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("status", approved ? "approved" : "denied");
        client.upsertDocument("parentalApprovals/" + id, fields);
    }

    public int latestBuild() throws IOException, InterruptedException {
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("config/version");
        Object latest = doc == null ? null : doc.fields().get("latestBuild");
        return latest instanceof Number ? ((Number) latest).intValue() : 0;
    }

    public List<BlockedPlayer> listBlocked() throws IOException, InterruptedException {
        List<BlockedPlayer> result = new ArrayList<>();
        String json = signals.get("blocks/" + PlayerIdentity.localUuid(), "");
        if (json == null) {
            return result;
        }
        JsonElement parsed = Json.parse(json);
        if (!parsed.isJsonObject()) {
            return result;
        }
        for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
            try {
                UUID blocked = UUID.fromString(entry.getKey());
                String name = entry.getValue().isJsonObject() && entry.getValue().getAsJsonObject().has("name")
                        ? entry.getValue().getAsJsonObject().get("name").getAsString() : blocked.toString();
                result.add(new BlockedPlayer(blocked, name));
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    public void blockPlayer(UUID target, String targetName) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        Map<String, Object> fields = new HashMap<>();
        fields.put("blocker", me.toString());
        fields.put("blocked", target.toString());
        fields.put("blockedName", targetName == null ? "" : targetName);
        fields.put("createdAt", System.currentTimeMillis());
        if (client.getDocument("blocks/" + me + "_" + target) == null) {
            client.upsertDocument("blocks/" + me + "_" + target, fields);
        }
        JsonObject entry = new JsonObject();
        entry.addProperty("name", targetName == null ? "" : targetName);
        signals.put("blocks/" + me + "/" + target, entry.toString());
        try {
            client.deleteDocument("friendships/" + pairId(me, target));
        } catch (Exception ignored) {
        }
        deleteFriendRequestBetween(me, target);
        deleteFriendRequestBetween(target, me);
        String[][] queries = {{"partyInvites", "toUuid"}, {"gameInvites", "toUuid"}};
        for (String[] query : queries) {
            try {
                for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, query[0], query[1], me.toString())) {
                    if (target.toString().equals(doc.fields().get("fromUuid"))) {
                        client.deleteDocument(query[0] + "/" + doc.id());
                    }
                }
            } catch (Exception ignored) {
            }
        }
        try {
            String inbox = signals.get("inbox/" + me, "orderBy=%22fromUuid%22&equalTo=%22" + target + "%22");
            if (inbox != null && Json.parse(inbox).isJsonObject()) {
                for (String id : Json.keys(Json.parse(inbox).getAsJsonObject())) {
                    signals.delete("inbox/" + me + "/" + id);
                }
            }
        } catch (Exception ignored) {
        }
        sharedKeyCache.keySet().removeIf(key -> key.startsWith(target + ":"));
    }

    public void unblockPlayer(UUID target) throws IOException, InterruptedException {
        client.deleteDocument("blocks/" + PlayerIdentity.localUuid() + "_" + target);
        signals.delete("blocks/" + PlayerIdentity.localUuid() + "/" + target);
    }

    public void submitReport(UUID reported, String reportedName, String reason, String context) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        String shortContext = context == null ? "" : context;
        if (shortContext.length() > 8500) {
            shortContext = shortContext.substring(shortContext.length() - 8500);
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("reporterUuid", me.toString());
        fields.put("reporterName", PlayerIdentity.localUsername());
        fields.put("reportedUuid", reported.toString());
        fields.put("reportedName", reportedName == null ? "" : reportedName);
        fields.put("reason", reason == null ? "" : (reason.length() > 500 ? reason.substring(0, 500) : reason));
        fields.put("context", shortContext);
        fields.put("createdAt", System.currentTimeMillis());
        client.upsertDocument("reports/" + me + "_" + reported, fields);
    }

    public static final class JoinFailure {
        private final String id;
        private final String joinerName;
        private final List<String> missing;

        public JoinFailure(String id, String joinerName, List<String> missing) {
            this.id = id;
            this.joinerName = joinerName;
            this.missing = missing;
        }

        public String id() { return id; }

        public String joinerName() { return joinerName; }

        public List<String> missing() { return missing; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof JoinFailure)) return false;
            JoinFailure that = (JoinFailure) o;
            return java.util.Objects.equals(id, that.id) && java.util.Objects.equals(joinerName, that.joinerName) && java.util.Objects.equals(missing, that.missing);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { id, joinerName, missing });
        }

        @Override
        public String toString() {
            return "JoinFailure[" + "id=" + id + ", " + "joinerName=" + joinerName + ", " + "missing=" + missing + "]";
        }
    }

    public void setHostMods(List<String> entries) throws IOException, InterruptedException {
        Map<String, Object> fields = new HashMap<>();
        fields.put("hostMods", new ArrayList<Object>(entries));
        client.upsertDocument("users/" + PlayerIdentity.localUuid(), fields);
    }

    public List<String> getHostMods(UUID host) throws IOException, InterruptedException {
        List<String> mods = new ArrayList<>();
        FirebaseRestClient.FirestoreDoc doc = client.getDocument("users/" + host);
        List<?> list;
        if (doc != null && (doc.fields().get("hostMods") instanceof List<?> && (list = (List<?>) doc.fields().get("hostMods")) != null)) {
            for (Object item : list) {
                mods.add(String.valueOf(item));
            }
        }
        return mods;
    }

    public void reportJoinFailure(UUID host, List<String> missingNames) throws IOException, InterruptedException {
        UUID me = PlayerIdentity.localUuid();
        Map<String, Object> fields = new HashMap<>();
        fields.put("hostUuid", host.toString());
        fields.put("joinerUuid", me.toString());
        fields.put("joinerName", PlayerIdentity.localUsername());
        fields.put("missing", new ArrayList<Object>(missingNames));
        fields.put("createdAt", System.currentTimeMillis());
        client.upsertDocument("joinFailures/" + host + "_" + me, fields);
    }

    public List<JoinFailure> pendingJoinFailures() throws IOException, InterruptedException {
        List<JoinFailure> result = new ArrayList<>();
        for (FirebaseRestClient.FirestoreDoc doc : client.queryEquals(null, "joinFailures", "hostUuid", PlayerIdentity.localUuid().toString())) {
            List<String> missing = new ArrayList<>();
            List<?> list;
            if ((doc.fields().get("missing") instanceof List<?> && (list = (List<?>) doc.fields().get("missing")) != null)) {
                for (Object item : list) {
                    missing.add(String.valueOf(item));
                }
            }
            result.add(new JoinFailure(doc.id(), String.valueOf(doc.fields().get("joinerName")), missing));
        }
        return result;
    }

    public void deleteJoinFailure(String id) throws IOException, InterruptedException {
        client.deleteDocument("joinFailures/" + id);
    }
}
