package caldoris.hearth.social;

import caldoris.hearth.backend.SocialModels;
import caldoris.hearth.crypto.CryptoBox;
import caldoris.hearth.identity.LocalKeyStore;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import caldoris.hearth.platform.Platform;

import java.net.URI;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Duration;
import java.util.List;

public final class Diagnostics {
    private Diagnostics() {
    }

    private static void say(final String text) {
        Platform.get().runOnClientThread(new Runnable() {
            @Override
            public void run() {
                Platform.get().chatLine(text);
            }
        });
    }

    public static void start() {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    run0();
                } catch (Throwable t) {
                    say("\u00a7cThe check itself failed: " + t);
                }
            }
        }, "hearth-diag");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run0() throws Exception {
        say("\u00a73[Hearth]\u00a7r \u00a7eRunning checks...");
        say("\u00a77Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        say("\u00a77Longest AES key allowed: " + javax.crypto.Cipher.getMaxAllowedKeyLength("AES") + " bits (need 256)");
        say("\u00a77Minecraft login: " + (PlayerIdentity.isReady() ? PlayerIdentity.localUsername() + " (" + PlayerIdentity.localUuid() + ")" : "NOT logged in"));

        String[] hosts = {"https://sessionserver.mojang.com/", caldoris.hearth.backend.FirebaseConfig.AUTH_SERVICE_URL, "https://firestore.googleapis.com/",
                "https://identitytoolkit.googleapis.com/", "https://securetoken.googleapis.com/"};
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        for (String host : hosts) {
            try {
                HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(host)).timeout(Duration.ofSeconds(8)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                say("\u00a7a" + host + " reachable (HTTP " + response.statusCode() + ")");
            } catch (Exception e) {
                say("\u00a7c" + host + " FAILED: " + e);
            }
        }

        try {
            LocalKeyStore keys = LocalKeyStore.get();
            String local = keys.publicKeyBase64();
            SocialModels.UserRecord self = SocialService.get().backend().getUser(PlayerIdentity.localUuid());
            if (local == null || local.isEmpty()) {
                say("\u00a7cThis device has no chat key yet.");
            } else if (self == null) {
                say("\u00a7cNo account record for you on the server yet.");
            } else if (local.equals(self.publicKeyBase64())) {
                say("\u00a7aYour chat key here matches the key published for your account.");
            } else {
                say("\u00a7cYour chat key on THIS device is different from the key published for your account ("
                        + shortKey(local) + " here, " + shortKey(self.publicKeyBase64()) + " on the server). "
                        + "Friends' messages to you may fail to decrypt until this is fixed.");
            }
            PrivateKey mine = keys.identityKeyPair().getPrivate();
            List<SocialModels.UserRecord> friends = SocialService.get().friendsSnapshot();
            int ok = 0;
            for (SocialModels.UserRecord friend : friends) {
                try {
                    String theirs = friend.publicKeyBase64();
                    if (theirs == null || theirs.isEmpty()) {
                        say("\u00a7c" + friend.username() + ": no chat key published yet (they need to start Hearth once).");
                        continue;
                    }
                    PublicKey publicKey = CryptoBox.decodePublicKey(theirs);
                    byte[] shared = CryptoBox.deriveSharedKey(mine, publicKey);
                    CryptoBox.Sealed sealed = CryptoBox.encrypt(shared, "ping");
                    if ("ping".equals(CryptoBox.decrypt(shared, sealed.nonceBase64(), sealed.ciphertextBase64()))) {
                        ok++;
                    }
                } catch (Exception e) {
                    say("\u00a7c" + friend.username() + ": " + e);
                }
            }
            say("\u00a77Friends with a usable chat key: " + ok + " of " + friends.size());
        } catch (Exception e) {
            say("\u00a7cKey check failed: " + e);
        }
        for (String line : SocialService.get().diagnosticLines()) {
            say("\u00a77" + line);
        }
        try {
            HttpResponse<String> rtdb = http.send(HttpRequest.newBuilder(URI.create(caldoris.hearth.backend.FirebaseConfig.REALTIME_DB_URL + ".json?shallow=true"))
                    .timeout(Duration.ofSeconds(8)).GET().build(), HttpResponse.BodyHandlers.ofString());
            say("\u00a7a" + caldoris.hearth.backend.FirebaseConfig.REALTIME_DB_URL + " reachable (HTTP " + rtdb.statusCode()
                    + ", 401 is normal: it needs sign-in)");
        } catch (Exception e) {
            say("\u00a7cThe message database FAILED: " + e);
        }
        loopback();
        say("\u00a77Done. Also look in the game's latest.log for lines starting with [Hearth].");
    }

    private static void loopback() {
        caldoris.hearth.backend.SocialBackend backend = SocialService.get().backend();
        try {
            java.util.UUID me = PlayerIdentity.localUuid();
            PublicKey myKey = LocalKeyStore.get().identityKeyPair().getPublic();
            String marker = "hearth-diag-" + System.nanoTime();
            try {
                backend.sendDirectMessage(me, myKey, marker);
                say("\u00a7aTest message to yourself: SENT.");
            } catch (Exception e) {
                say("\u00a7cTest message to yourself: SEND FAILED: " + e
                        + "  (if this says you're blocked, the server refused the write: that is the problem)");
                return;
            }
            java.util.Map<java.util.UUID, PublicKey> known = new java.util.HashMap<java.util.UUID, PublicKey>();
            known.put(me, myKey);
            String foundId = null;
            int pending = 0;
            try {
                for (SocialModels.IncomingDirectMessage message : backend.fetchPendingDirectMessages(known)) {
                    pending++;
                    if (marker.equals(message.plaintext())) {
                        foundId = message.messageId();
                    }
                }
            } catch (Exception e) {
                say("\u00a7cReading your inbox FAILED: " + e);
                return;
            }
            if (foundId == null) {
                say("\u00a7cThe test message was sent but did NOT come back when reading your inbox (" + pending + " readable messages there).");
            } else {
                say("\u00a7aTest message read back and decrypted: the message path works from this game. (" + pending + " readable in your inbox)");
                backend.deleteDirectMessages(java.util.Collections.singletonList(foundId));
            }
        } catch (Exception e) {
            say("\u00a7cMessage test failed: " + e);
        }
    }

    private static String shortKey(String key) {
        return key == null ? "none" : (key.length() <= 12 ? key : key.substring(key.length() - 12));
    }
}
