package caldoris.hearth.backend;

import caldoris.hearth.util.Json;
import caldoris.hearth.util.Compat;
import caldoris.hearth.identity.PlayerIdentity;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import caldoris.hearth.net.HttpClient;
import caldoris.hearth.net.HttpRequest;
import caldoris.hearth.net.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

public final class RealtimeSignals {
    private static final long RECONNECT_MIN_MILLIS = 1_000L;
    private static final long RECONNECT_MAX_MILLIS = 30_000L;
    private static final long SILENCE_LIMIT_MILLIS = 75_000L;

    private final FirebaseRestClient client;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private volatile Consumer<String> listener = kind -> { };
    private volatile BiConsumer<UUID, PresenceInfo> presenceListener = (uuid, info) -> { };
    private volatile long serverOffsetMillis = Long.MIN_VALUE;
    private volatile long lastFallbackPollMillis = 0L;
    private final Map<String, Long> lastSeenSignals = new ConcurrentHashMap<>();
    private volatile boolean polledOnce;
    private volatile boolean started;
    private volatile boolean connected;
    private volatile long lastLineMillis;
    private volatile Stream<String> currentStream;
    private String lastLoggedError = "";

    public RealtimeSignals(FirebaseRestClient client) {
        this.client = client;
    }

    public static boolean isConfigured() {
        return !FirebaseConfig.REALTIME_DB_URL.startsWith("PUT-YOUR-");
    }

    public boolean isConnected() {
        return connected;
    }

    public void setListener(Consumer<String> listener) {
        this.listener = listener;
    }

    public void setPresenceListener(BiConsumer<UUID, PresenceInfo> listener) {
        this.presenceListener = listener;
    }

    public long serverNowMillis() {
        long offset = serverOffsetMillis;
        return System.currentTimeMillis() + (offset == Long.MIN_VALUE ? 0L : offset);
    }

    public synchronized void start() {
        if (started || !isConfigured()) {
            return;
        }
        started = true;
        Thread reader = new Thread(this::streamLoop, "hearth-signals");
        reader.setDaemon(true);
        reader.start();

        ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "hearth-signals-watchdog");
            thread.setDaemon(true);
            return thread;
        });
        watchdog.scheduleWithFixedDelay(this::dropStreamIfSilent, 15, 15, TimeUnit.SECONDS);
    }

    private void streamLoop() {
        long backoff = RECONNECT_MIN_MILLIS;
        while (true) {
            try {
                if (!PlayerIdentity.isReady()) {
                    Thread.sleep(1_000L);
                    continue;
                }
                String token = client.ensureAuthToken();
                URI uri = URI.create(base() + "/signals/" + PlayerIdentity.localUuid() + ".json?auth="
                        + Compat.urlEncode(token));
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .header("Accept", "text/event-stream")
                        .GET()
                        .build();
                HttpResponse<Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());
                if (response.statusCode() != 200) {
                    response.body().close();
                    throw new IOException("Realtime Database answered " + response.statusCode()
                            + " (has database.rules.json been published, and is REALTIME_DB_URL correct?)");
                }

                backoff = RECONNECT_MIN_MILLIS;
                lastLineMillis = System.currentTimeMillis();
                try (Stream<String> lines = response.body()) {
                    currentStream = lines;
                    connected = true;
                    readEvents(lines.iterator());
                } finally {
                    connected = false;
                    currentStream = null;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                logOnce(e);
            }
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            backoff = Math.min(backoff * 2, RECONNECT_MAX_MILLIS);
        }
    }

    private void readEvents(Iterator<String> lines) {
        String event = "";
        while (lines.hasNext()) {
            String line = lines.next();
            lastLineMillis = System.currentTimeMillis();
            if (line.startsWith("event:")) {
                event = line.substring(6).trim();
            } else if (line.startsWith("data:")) {
                switch (event) {
                    case "put":
                    case "patch": handleData(line.substring(5).trim()); break;
                    case "auth_revoked":
                    case "cancel": {
                        return;
                    }
                    default: break;
                }
            }
        }
    }

    private void handleData(String dataJson) {
        try {
            JsonElement parsed = Json.parse(dataJson);
            if (!parsed.isJsonObject()) {
                listener.accept("*");
                return;
            }
            JsonObject event = parsed.getAsJsonObject();
            String path = event.has("path") ? event.get("path").getAsString() : "/";
            JsonElement data = event.get("data");
            if (path.equals("/")) {
                if (data != null && data.isJsonObject() && data.getAsJsonObject().has("p")
                        && data.getAsJsonObject().get("p").isJsonObject()) {
                    deliverPresenceMap(data.getAsJsonObject().get("p").getAsJsonObject());
                }
                listener.accept("*");
            } else if (path.equals("/p")) {
                if (data != null && data.isJsonObject()) {
                    deliverPresenceMap(data.getAsJsonObject());
                }
            } else if (path.startsWith("/p/")) {
                String who = path.substring(3);
                int slash = who.indexOf('/');
                deliverPresence(slash > 0 ? who.substring(0, slash) : who, slash > 0 ? null : data);
            } else {
                String kind = path.substring(1);
                int slash = kind.indexOf('/');
                listener.accept(slash > 0 ? kind.substring(0, slash) : kind);
            }
        } catch (RuntimeException e) {
            listener.accept("*");
        }
    }

    private void deliverPresenceMap(JsonObject map) {
        for (Map.Entry<String, JsonElement> entry : map.entrySet()) {
            deliverPresence(entry.getKey(), entry.getValue());
        }
    }

    private void deliverPresence(String uuid, JsonElement value) {
        try {
            UUID who = UUID.fromString(uuid);
            if (value == null || !value.isJsonObject() || !value.getAsJsonObject().has("s")) {
                presenceListener.accept(who, null);
                return;
            }
            JsonObject o = value.getAsJsonObject();
            presenceListener.accept(who, new PresenceInfo(o.get("s").getAsString(),
                    o.has("t") ? o.get("t").getAsLong() : 0L,
                    o.has("j") ? o.get("j").getAsBoolean() : null,
                    o.has("a") ? o.get("a").getAsString() : null,
                    o.has("w") ? o.get("w").getAsString() : "",
                    o.has("o") ? o.get("o").getAsLong() : 0L,
                    o.has("h") && o.get("h").getAsBoolean()));
        } catch (RuntimeException ignored) {
        }
    }

    public Set<String> pollChangedKinds() {
        Set<String> changed = new java.util.HashSet<>();
        long now = System.currentTimeMillis();
        if (now - lastFallbackPollMillis < 10_000L) {
            return changed;
        }
        lastFallbackPollMillis = now;
        try {
            String body = get("signals/" + PlayerIdentity.localUuid(), "");
            if (!polledOnce) {
                polledOnce = true;
                changed.add("*");
            }
            if (body != null) {
                JsonElement parsed = Json.parse(body);
                if (parsed.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
                        if (entry.getKey().equals("p")) {
                            if (entry.getValue().isJsonObject()) {
                                deliverPresenceMap(entry.getValue().getAsJsonObject());
                            }
                            continue;
                        }
                        long value = entry.getValue().isJsonPrimitive() ? entry.getValue().getAsLong() : 0L;
                        Long before = lastSeenSignals.put(entry.getKey(), value);
                        if (before == null || before != value) {
                            changed.add(entry.getKey());
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return changed;
    }

    private void dropStreamIfSilent() {
        Stream<String> stream = currentStream;
        if (stream != null && System.currentTimeMillis() - lastLineMillis > SILENCE_LIMIT_MILLIS) {
            try {
                stream.close();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void logOnce(Exception e) {
        String message = e.toString();
        if (!message.equals(lastLoggedError)) {
            lastLoggedError = message;
            System.err.println("[Hearth] Realtime signal connection problem (will keep retrying): " + message);
        }
    }

    public void bump(UUID target, String kind) {
        bumpAll(Compat.listOf(target), kind);
    }

    public void bumpAll(Collection<UUID> targets, String kind) {
        if (!isConfigured() || targets == null || targets.isEmpty()) {
            return;
        }
        try {
            String token = client.ensureAuthToken();
            List<CompletableFuture<?>> pending = new ArrayList<>();
            for (UUID target : targets) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/signals/" + target + "/" + kind + ".json?print=silent&auth="
                                + Compat.urlEncode(token)))
                        .timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString("{\".sv\":\"timestamp\"}"))
                        .build();
                pending.add(http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).exceptionally(e -> null));
            }
            CompletableFuture.allOf(pending.toArray(new CompletableFuture[0])).get(4, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        }
    }

    private HttpRequest.Builder rtdb(String path, String query) throws IOException, InterruptedException {
        String token = client.ensureAuthToken();
        return HttpRequest.newBuilder(URI.create(base() + "/" + path + ".json?auth="
                        + Compat.urlEncode(token) + (query == null || query.isEmpty() ? "" : "&" + query)))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
    }

    private void check(HttpResponse<String> response) throws IOException {
        int status = response.statusCode();
        if (status / 100 != 2) {
            if ((status == 401 || status == 403) && isBanned()) {
                throw new BannedException();
            }
            throw new IOException("Realtime Database request failed (" + status + ")");
        }
    }

    public String get(String path, String query) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(rtdb(path, query).GET().build(), HttpResponse.BodyHandlers.ofString());
        check(response);
        String body = response.body();
        return body == null || Compat.isBlank(body) || body.trim().equals("null") ? null : body;
    }

    public String push(String path, String json) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(rtdb(path, null).POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
        check(response);
        return Json.parse(response.body()).getAsJsonObject().get("name").getAsString();
    }

    public void put(String path, String json) throws IOException, InterruptedException {
        check(http.send(rtdb(path, "print=silent").PUT(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString()));
    }

    public void delete(String path) throws IOException, InterruptedException {
        check(http.send(rtdb(path, "print=silent").DELETE().build(), HttpResponse.BodyHandlers.ofString()));
    }

    public static final class PresenceInfo {
        private final String state;
        private final long lastSeen;
        private final Boolean joinable;
        private final String joinAddress;
        private final String where;
        private final long offlineSince;
        private final boolean hideSeen;

        public PresenceInfo(String state, long lastSeen, Boolean joinable, String joinAddress) {
            this(state, lastSeen, joinable, joinAddress, "", 0L, false);
        }

        public PresenceInfo(String state, long lastSeen, Boolean joinable, String joinAddress, String where, long offlineSince, boolean hideSeen) {
            this.state = state;
            this.lastSeen = lastSeen;
            this.joinable = joinable;
            this.joinAddress = joinAddress;
            this.where = where == null ? "" : where;
            this.offlineSince = offlineSince;
            this.hideSeen = hideSeen;
        }

        public String where() { return where; }

        public long offlineSince() { return offlineSince; }

        public boolean hideSeen() { return hideSeen; }

        public String state() { return state; }

        public long lastSeen() { return lastSeen; }

        public Boolean joinable() { return joinable; }

        public String joinAddress() { return joinAddress; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PresenceInfo)) return false;
            PresenceInfo that = (PresenceInfo) o;
            return java.util.Objects.equals(state, that.state) && lastSeen == that.lastSeen && java.util.Objects.equals(joinable, that.joinable)
                    && java.util.Objects.equals(joinAddress, that.joinAddress) && where.equals(that.where) && offlineSince == that.offlineSince
                    && hideSeen == that.hideSeen;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { state, lastSeen, joinable, joinAddress, where, offlineSince, hideSeen });
        }

        @Override
        public String toString() {
            return "PresenceInfo[" + "state=" + state + ", " + "lastSeen=" + lastSeen + ", " + "joinable=" + joinable + ", " + "joinAddress=" + joinAddress + "]";
        }
    }

    public boolean putPresence(String state) {
        return putPresence(state, false, false);
    }

    public boolean putPresence(String state, boolean markOfflineSince, boolean hideSeen) {
        if (!isConfigured()) {
            return false;
        }
        try {
            JsonObject fields = new JsonObject();
            fields.addProperty("state", state);
            fields.add("lastSeen", serverTimestamp());
            fields.addProperty("hideSeen", hideSeen);
            if (markOfflineSince) {
                fields.add("offlineSince", serverTimestamp());
            }
            String token = client.ensureAuthToken();
            HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/presence/" + PlayerIdentity.localUuid()
                            + ".json?print=silent&auth=" + Compat.urlEncode(token)))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(fields.toString()))
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            boolean ok = response.statusCode() / 100 == 2;
            if (ok) {
                learnServerOffset();
            }
            return ok;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public void publishPresenceTo(Collection<UUID> friends, String state, boolean joinable, String joinAddress) {
        publishPresenceTo(friends, state, joinable, joinAddress, "", 0L, false);
    }

    public void publishPresenceTo(Collection<UUID> friends, String state, boolean joinable, String joinAddress,
                                  String where, long offlineSince, boolean hideSeen) {
        if (!isConfigured() || friends == null || friends.isEmpty()) {
            return;
        }
        try {
            String token = client.ensureAuthToken();
            JsonObject body = new JsonObject();
            body.addProperty("s", state);
            body.add("t", serverTimestamp());
            body.addProperty("j", joinable);
            body.addProperty("a", joinAddress == null ? "" : joinAddress);
            body.addProperty("w", where == null ? "" : where);
            body.addProperty("o", offlineSince);
            body.addProperty("h", hideSeen);
            String json = body.toString();
            UUID me = PlayerIdentity.localUuid();
            for (UUID friend : friends) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/signals/" + friend + "/p/" + me + ".json?print=silent&auth="
                                + Compat.urlEncode(token)))
                        .timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(json))
                        .build();
                http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        }
    }

    private static JsonObject serverTimestamp() {
        JsonObject placeholder = new JsonObject();
        placeholder.addProperty(".sv", "timestamp");
        return placeholder;
    }

    private void learnServerOffset() {
        if (serverOffsetMillis != Long.MIN_VALUE) {
            return;
        }
        try {
            long before = System.currentTimeMillis();
            String body = get("presence/" + PlayerIdentity.localUuid() + "/lastSeen", "");
            long after = System.currentTimeMillis();
            if (body != null) {
                serverOffsetMillis = Long.parseLong(body.trim()) - (before + after) / 2;
            }
        } catch (Exception ignored) {
        }
    }

    public boolean isBanned() {
        if (!isConfigured()) {
            return false;
        }
        try {
            return get("bans/" + PlayerIdentity.localUuid(), "") != null;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean putHosting(boolean joinable, String joinAddress) {
        return putHosting(joinable, joinAddress, "");
    }

    public boolean putHosting(boolean joinable, String joinAddress, String where) {
        if (!isConfigured()) {
            return false;
        }
        try {
            String token = client.ensureAuthToken();
            JsonObject body = new JsonObject();
            body.addProperty("joinable", joinable);
            body.addProperty("joinAddress", joinAddress == null ? "" : joinAddress);
            body.addProperty("where", where == null ? "" : where);
            HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/presence/" + PlayerIdentity.localUuid()
                            + ".json?print=silent&auth=" + Compat.urlEncode(token)))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() / 100 == 2;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public Map<UUID, PresenceInfo> getPresences(Collection<UUID> uuids) {
        Map<UUID, PresenceInfo> result = new HashMap<>();
        if (!isConfigured() || uuids == null || uuids.isEmpty()) {
            return result;
        }
        try {
            String token = client.ensureAuthToken();
            Map<UUID, CompletableFuture<HttpResponse<String>>> pending = new HashMap<>();
            for (UUID uuid : uuids) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(base() + "/presence/" + uuid + ".json?auth="
                                + Compat.urlEncode(token)))
                        .timeout(Duration.ofSeconds(8))
                        .GET()
                        .build();
                pending.put(uuid, http.sendAsync(request, HttpResponse.BodyHandlers.ofString()));
            }
            for (Map.Entry<UUID, CompletableFuture<HttpResponse<String>>> entry : pending.entrySet()) {
                try {
                    HttpResponse<String> response = entry.getValue().get(10, TimeUnit.SECONDS);
                    if (response.statusCode() / 100 != 2) {
                        continue;
                    }
                    JsonElement parsed = Json.parse(response.body());
                    if (!parsed.isJsonObject()) {
                        continue;
                    }
                    JsonObject object = parsed.getAsJsonObject();
                    if (object.has("state") && object.has("lastSeen")) {
                        result.put(entry.getKey(), new PresenceInfo(object.get("state").getAsString(), object.get("lastSeen").getAsLong(),
                                object.has("joinable") ? object.get("joinable").getAsBoolean() : null,
                                object.has("joinAddress") ? object.get("joinAddress").getAsString() : null,
                                object.has("where") ? object.get("where").getAsString() : "",
                                object.has("offlineSince") && object.get("offlineSince").isJsonPrimitive() ? object.get("offlineSince").getAsLong() : 0L,
                                object.has("hideSeen") && object.get("hideSeen").getAsBoolean()));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        }
        return result;
    }

    private static String base() {
        String url = FirebaseConfig.REALTIME_DB_URL.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
