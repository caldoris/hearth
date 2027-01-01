package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.ChatPiece;
import caldoris.hearth.platform.Platform;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import caldoris.hearth.HearthConstants;
import caldoris.hearth.backend.FirebaseConfig;
import caldoris.hearth.backend.MinecraftLogin;
import caldoris.hearth.backend.MojangLookup;
import caldoris.hearth.backend.BannedException;
import caldoris.hearth.backend.SocialBackend;
import caldoris.hearth.backend.SocialModels.*;
import caldoris.hearth.crypto.CryptoBox;
import caldoris.hearth.backend.RealtimeSignals.PresenceInfo;
import caldoris.hearth.identity.LocalKeyStore;
import caldoris.hearth.identity.PlayerIdentity;

import java.io.IOException;
import java.security.PublicKey;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class SocialService {
    private static final SocialService INSTANCE = new SocialService();
    private static final long TICK_SECONDS = 1;
    private static final long POLL_ACTIVE_MILLIS = 3_000;
    private static final long POLL_PLAYING_MILLIS = 8_000;
    private static final long POLL_BACKGROUND_MILLIS = 30_000;
    private static final long ACTIVITY_WINDOW_MILLIS = 60_000;
    private static final long HEARTBEAT_INTERVAL_MILLIS = 300_000;
    public static final long PRESENCE_STALE_AFTER_MILLIS = 660_000;

    public static final int MAX_PENDING_FRIEND_REQUESTS = 20;

    private final SocialBackend backend = new SocialBackend();
    private final GroupChats groupChats = new GroupChats(backend, this::isBlocked);
    private final Set<UUID> replyHintShown = java.util.Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Set<UUID> blockedUuids = ConcurrentHashMap.newKeySet();
    private final List<BlockedPlayer> blockedList = new CopyOnWriteArrayList<>();
    private volatile long lastBlocksRefreshMillis = 0L;
    private final Map<UUID, Long> friendDocFetchedAt = new ConcurrentHashMap<>();
    private final TranscriptStore transcriptStore = new TranscriptStore();
    private final HistorySync historySync = new HistorySync(backend, transcriptStore);
    private final ParentalControls parental = ParentalControls.get();
    private final Outbox outbox = new Outbox();
    private volatile long lastOutboxMillis;
    private volatile long lastParentalRefreshMillis;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "hearth-worker");
        thread.setDaemon(true);
        return thread;
    });

    private volatile boolean started = false;
    private volatile boolean registered = false;
    private volatile long lastHeartbeatMillis = 0L;
    private volatile boolean myJoinable = false;

    private final Map<UUID, UserRecord> friendCache = new LinkedHashMap<>();
    private final List<FriendRequest> incomingRequests = new CopyOnWriteArrayList<>();
    private final List<PartyInvite> incomingPartyInvites = new CopyOnWriteArrayList<>();
    private volatile PartyInfo currentParty;
    private final Map<UUID, PublicKey> publicKeyCache = new LinkedHashMap<>();
    private final Set<String> seenIncomingRequestIds = new HashSet<>();
    private final Set<String> seenPartyInviteIds = new HashSet<>();
    private final Set<String> notifiedFriendRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> notifiedPartyInviteIds = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> seenByThem = new ConcurrentHashMap<>();
    private final Map<UUID, Long> unreadDividers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> closedChats = new ConcurrentHashMap<>();
    private volatile long partyUnreadDividerMillis;
    private final List<RawPartyMessage> partyRaw = new ArrayList<>();
    private final Map<UUID, String> partyAuthorNames = new HashMap<>();
    private final Set<String> pendingSendIds = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<TranscriptLine>> pendingDirectLines = new HashMap<>();
    private final List<TranscriptLine> pendingPartyLines = new ArrayList<>();
    private final Map<String, long[]> pendingPinAt = new ConcurrentHashMap<>();
    private final Map<String, String> pendingPinBy = new ConcurrentHashMap<>();

    private static final class RawPartyMessage {
        private final String messageId;
        private final UUID from;
        private final ChatPayload.Parsed parsed;
        private final long atMillis;

        public RawPartyMessage(String messageId, UUID from, ChatPayload.Parsed parsed, long atMillis) {
            this.messageId = messageId;
            this.from = from;
            this.parsed = parsed;
            this.atMillis = atMillis;
        }

        public String messageId() { return messageId; }

        public UUID from() { return from; }

        public ChatPayload.Parsed parsed() { return parsed; }

        public long atMillis() { return atMillis; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RawPartyMessage)) return false;
            RawPartyMessage that = (RawPartyMessage) o;
            return java.util.Objects.equals(messageId, that.messageId) && java.util.Objects.equals(from, that.from) && java.util.Objects.equals(parsed, that.parsed) && atMillis == that.atMillis;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { messageId, from, parsed, atMillis });
        }

        @Override
        public String toString() {
            return "RawPartyMessage[" + "messageId=" + messageId + ", " + "from=" + from + ", " + "parsed=" + parsed + ", " + "atMillis=" + atMillis + "]";
        }
    }

    private static final class DirectControl {
        private final IncomingDirectMessage message;
        private final ChatPayload.Parsed parsed;

        public DirectControl(IncomingDirectMessage message, ChatPayload.Parsed parsed) {
            this.message = message;
            this.parsed = parsed;
        }

        public IncomingDirectMessage message() { return message; }

        public ChatPayload.Parsed parsed() { return parsed; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DirectControl)) return false;
            DirectControl that = (DirectControl) o;
            return java.util.Objects.equals(message, that.message) && java.util.Objects.equals(parsed, that.parsed);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { message, parsed });
        }

        @Override
        public String toString() {
            return "DirectControl[" + "message=" + message + ", " + "parsed=" + parsed + "]";
        }
    }
    private final List<TranscriptLine> partyLog = new ArrayList<>();
    private final Set<String> partyLogIds = new HashSet<>();
    private volatile String partyLogPartyId;
    private final Map<UUID, String> pendingOutgoingRequests = new LinkedHashMap<>();
    private final List<FriendRequest> outgoingRequests = new CopyOnWriteArrayList<>();
    private volatile boolean firstPollDone = false;

    private final Set<String> viewedFriendRequestIds = ConcurrentHashMap.newKeySet();
    private final Set<String> viewedPartyInviteIds = ConcurrentHashMap.newKeySet();
    private volatile boolean badgesLoaded = false;

    private volatile UserSettings settings = new UserSettings();
    private volatile boolean settingsLoaded = false;
    private volatile boolean hostingJoinable = false;
    private volatile boolean singlePlayer = false;
    private volatile String hostingAddress = null;
    private static final class ReceivedAddress {
        private final String address;
        private final long atMillis;

        public ReceivedAddress(String address, long atMillis) {
            this.address = address;
            this.atMillis = atMillis;
        }

        public String address() { return address; }

        public long atMillis() { return atMillis; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ReceivedAddress)) return false;
            ReceivedAddress that = (ReceivedAddress) o;
            return java.util.Objects.equals(address, that.address) && atMillis == that.atMillis;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { address, atMillis });
        }

        @Override
        public String toString() {
            return "ReceivedAddress[" + "address=" + address + ", " + "atMillis=" + atMillis + "]";
        }
    }
    private final Map<UUID, ReceivedAddress> receivedGameAddresses = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> mutualFriendCache = new ConcurrentHashMap<>();

    private final Map<UUID, String> otherChats = new LinkedHashMap<>();
    private final Map<UUID, UserRecord> otherChatRecords = new ConcurrentHashMap<>();
    public static final class OtherChat {
        private final UUID uuid;
        private final String name;

        public OtherChat(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof OtherChat)) return false;
            OtherChat that = (OtherChat) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name });
        }

        @Override
        public String toString() {
            return "OtherChat[" + "uuid=" + uuid + ", " + "name=" + name + "]";
        }
    }

    private final Map<UUID, Presence> lastFriendPresence = new ConcurrentHashMap<>();
    private final Map<UUID, Long> mutualFriendCheckedAt = new ConcurrentHashMap<>();

    private volatile boolean socialScreenOpen = false;
    private volatile long lastActivityMillis = 0L;
    private long lastPollStartMillis = 0L;
    private long lastFriendsRefreshMillis = 0L;
    private long lastRequestsRefreshMillis = 0L;
    private long lastPartyStateRefreshMillis = 0L;
    private volatile List<UUID> cachedFriendUuids;
    private volatile boolean friendsLoaded;
    private long friendListFetchedMillis = 0L;
    private final Set<String> seenPartyMessageIds = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicBoolean signalPending = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final Set<String> pendingKinds = ConcurrentHashMap.newKeySet();
    private volatile long lastFullCheckMillis = 0L;
    private volatile long lastBanCheckMillis = 0L;
    private volatile long lastSocialLaneMillis = 0L;
    private volatile long lastFriendsLaneMillis = 0L;
    private volatile long lastPartyLaneMillis = 0L;
    private volatile boolean banned = false;
    private volatile long lastSignalPollMillis = 0L;
    private long lastPartyChatPollMillis = 0L;
    private volatile long partyFetchCursorMillis = 0L;

    private static final long PARTY_MARKER_SYNC_MILLIS = 600_000L;
    private final Map<String, IncomingDirectMessage> pendingDirect = new LinkedHashMap<>();
    private final Set<String> consumedDirectIds = ConcurrentHashMap.newKeySet();
    private final Set<String> notifiedDirectIds = ConcurrentHashMap.newKeySet();

    private final List<IncomingPartyMessage> pendingParty = new ArrayList<>();
    private volatile String partyCursorPartyId;
    private volatile long partyReadMillis = 0L;
    private volatile long partyNotifiedMillis = 0L;
    private volatile long partyAppendedMillis = 0L;
    private volatile long partyLatestFetchedMillis = 0L;
    private long lastPartyMarkerSyncMillis = 0L;
    private volatile boolean warnedMissingPartyKey = false;

    private volatile boolean loginFailureShown = false;
    private volatile UUID openDirectChatUuid;
    private volatile boolean partyChatOpen = false;

    public static final class MenuView {
        private final boolean open;
        private final boolean friendsList;
        private final boolean friendRequests;
        private final boolean partyInvites;
        private final boolean partyMembers;

        public MenuView(boolean open, boolean friendsList, boolean friendRequests, boolean partyInvites, boolean partyMembers) {
            this.open = open;
            this.friendsList = friendsList;
            this.friendRequests = friendRequests;
            this.partyInvites = partyInvites;
            this.partyMembers = partyMembers;
        }

        public boolean open() { return open; }

        public boolean friendsList() { return friendsList; }

        public boolean friendRequests() { return friendRequests; }

        public boolean partyInvites() { return partyInvites; }

        public boolean partyMembers() { return partyMembers; }

        public static final MenuView CLOSED = new MenuView(false, false, false, false, false);

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MenuView)) return false;
            MenuView that = (MenuView) o;
            return open == that.open && friendsList == that.friendsList && friendRequests == that.friendRequests && partyInvites == that.partyInvites && partyMembers == that.partyMembers;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { open, friendsList, friendRequests, partyInvites, partyMembers });
        }

        @Override
        public String toString() {
            return "MenuView[" + "open=" + open + ", " + "friendsList=" + friendsList + ", " + "friendRequests=" + friendRequests + ", " + "partyInvites=" + partyInvites + ", " + "partyMembers=" + partyMembers + "]";
        }
    }

    private volatile MenuView menuView = MenuView.CLOSED;

    public enum LockTarget {NONE, DIRECT, PARTY, GROUP}

    private volatile LockTarget lockTarget = LockTarget.NONE;
    private volatile UUID lockedFriendUuid;
    private volatile String lockedGroupId;
    private volatile UUID lastDirectMessageSender;

    public static final class TranscriptLine {
        private final boolean outgoing;
        private final String authorName;
        private final String text;
        private final long atMillis;
        private final String id;
        private final boolean edited;
        private final String authorUuid;
        private final String replyId;
        private final String replyAuthor;
        private final String replyText;
        private final long pinnedAt;
        private final String pinnedBy;
        private final String imageId;
        private final int imageW;
        private final int imageH;

        public TranscriptLine(boolean outgoing, String authorName, String text, long atMillis, String id, boolean edited, String authorUuid, String replyId, String replyAuthor, String replyText, long pinnedAt, String pinnedBy, String imageId, int imageW, int imageH) {
            this.outgoing = outgoing;
            this.authorName = authorName;
            this.text = text;
            this.atMillis = atMillis;
            this.id = id;
            this.edited = edited;
            this.authorUuid = authorUuid;
            this.replyId = replyId;
            this.replyAuthor = replyAuthor;
            this.replyText = replyText;
            this.pinnedAt = pinnedAt;
            this.pinnedBy = pinnedBy;
            this.imageId = imageId;
            this.imageW = imageW;
            this.imageH = imageH;
        }

        public boolean outgoing() { return outgoing; }

        public String authorName() { return authorName; }

        public String text() { return text; }

        public long atMillis() { return atMillis; }

        public String id() { return id; }

        public boolean edited() { return edited; }

        public String authorUuid() { return authorUuid; }

        public String replyId() { return replyId; }

        public String replyAuthor() { return replyAuthor; }

        public String replyText() { return replyText; }

        public long pinnedAt() { return pinnedAt; }

        public String pinnedBy() { return pinnedBy; }

        public String imageId() { return imageId; }

        public int imageW() { return imageW; }

        public int imageH() { return imageH; }

        public TranscriptLine(boolean outgoing, String authorName, String text, long atMillis) {
            this(outgoing, authorName, text, atMillis, null, false, null, null, null, null, 0L, null, null, 0, 0);
        }

        public TranscriptLine(boolean outgoing, String authorName, String text, long atMillis,
                              String id, boolean edited, String authorUuid) {
            this(outgoing, authorName, text, atMillis, id, edited, authorUuid, null, null, null, 0L, null, null, 0, 0);
        }

        public TranscriptLine withText(String newText, boolean wasEdited) {
            return new TranscriptLine(outgoing, authorName, newText, atMillis, id, wasEdited, authorUuid,
                    replyId, replyAuthor, replyText, pinnedAt, pinnedBy, imageId, imageW, imageH);
        }

        public TranscriptLine withPin(long at, String by) {
            return new TranscriptLine(outgoing, authorName, text, atMillis, id, edited, authorUuid,
                    replyId, replyAuthor, replyText, at, by, imageId, imageW, imageH);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TranscriptLine)) return false;
            TranscriptLine that = (TranscriptLine) o;
            return outgoing == that.outgoing && java.util.Objects.equals(authorName, that.authorName) && java.util.Objects.equals(text, that.text) && atMillis == that.atMillis && java.util.Objects.equals(id, that.id) && edited == that.edited && java.util.Objects.equals(authorUuid, that.authorUuid) && java.util.Objects.equals(replyId, that.replyId) && java.util.Objects.equals(replyAuthor, that.replyAuthor) && java.util.Objects.equals(replyText, that.replyText) && pinnedAt == that.pinnedAt && java.util.Objects.equals(pinnedBy, that.pinnedBy) && java.util.Objects.equals(imageId, that.imageId) && imageW == that.imageW && imageH == that.imageH;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { outgoing, authorName, text, atMillis, id, edited, authorUuid, replyId, replyAuthor, replyText, pinnedAt, pinnedBy, imageId, imageW, imageH });
        }

        @Override
        public String toString() {
            return "TranscriptLine[" + "outgoing=" + outgoing + ", " + "authorName=" + authorName + ", " + "text=" + text + ", " + "atMillis=" + atMillis + ", " + "id=" + id + ", " + "edited=" + edited + ", " + "authorUuid=" + authorUuid + ", " + "replyId=" + replyId + ", " + "replyAuthor=" + replyAuthor + ", " + "replyText=" + replyText + ", " + "pinnedAt=" + pinnedAt + ", " + "pinnedBy=" + pinnedBy + ", " + "imageId=" + imageId + ", " + "imageW=" + imageW + ", " + "imageH=" + imageH + "]";
        }
    }

    private SocialService() {
        groupChats.setAnnouncer(this::announceNewGroupMessages);
    }

    public SocialBackend backend() {
        return backend;
    }

    public List<String> diagnosticLines() {
        List<String> out = new ArrayList<>();
        out.add("Service started: " + started + "; live connection up: " + backend.realtimeConnected());
        out.add("Who may message you: " + settings.messages);
        StringBuilder locks = new StringBuilder();
        for (ParentalControls.Control control : ParentalControls.Control.values()) {
            if (parental.isLocked(control)) {
                locks.append(locks.length() == 0 ? "" : ", ").append(control.key());
            }
        }
        out.add("Parental locks active: " + (locks.length() == 0 ? "none" : locks));
        synchronized (pendingDirect) {
            out.add("Blocked players: " + blockedUuids.size() + "; incoming messages held: " + pendingDirect.size()
                    + "; messages already in history: " + consumedDirectIds.size());
        }
        long ago = lastLoggedProblemMillis == 0L ? 0L : (System.currentTimeMillis() - lastLoggedProblemMillis) / 1000L;
        out.add("Last background problem: " + (lastLoggedProblem.isEmpty() ? "none" : lastLoggedProblem + " (" + ago + " s ago)"));
        return out;
    }

    public void putCape(String base64) throws java.io.IOException, InterruptedException {
        backend.putCape(base64);
    }

    public String getCape(UUID uuid) throws java.io.IOException, InterruptedException {
        return backend.getCape(uuid);
    }

    public String capeLibrary() throws java.io.IOException, InterruptedException {
        return backend.capeLibrary();
    }

    public void putLibraryCape(String id, String json) throws java.io.IOException, InterruptedException {
        backend.putLibraryCape(id, json);
    }

    public static SocialService get() {
        return INSTANCE;
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;

        if (!FirebaseConfig.isConfigured()) {
            return;
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                if (registered) {
                    backend.publishPresenceWithoutSaving(Presence.OFFLINE);
                    publishPresenceFeed(Presence.OFFLINE);
                }
            } catch (Exception ignored) {
            }
        }, "hearth-presence-shutdown"));

        executor.scheduleWithFixedDelay(this::scheduledPoll, 0, TICK_SECONDS, TimeUnit.SECONDS);
        historySync.start();

        backend.signals().setListener(this::onSignal);
        backend.signals().setPresenceListener(this::onPresenceFeed);
        backend.signals().start();
    }

    private void onSignal(String kind) {
        pendingKinds.add(kind);
        if (!signalPending.compareAndSet(false, true)) {
            return;
        }
        long wait = Math.max(0L, 1_500L - (System.currentTimeMillis() - lastSignalPollMillis));
        executor.schedule(() -> {
            signalPending.set(false);
            lastSignalPollMillis = System.currentTimeMillis();
            lastPollStartMillis = lastSignalPollMillis;
            pollSafely(true);
        }, wait, TimeUnit.MILLISECONDS);
    }

    private void notifyFriends() {
        publishPresenceFeed(allowedPresence(Presence.valueOf(LocalKeyStore.get().presence())));
    }

    private volatile long lastFeedPublishMillis = 0L;
    private volatile boolean feedDirty = false;

    private void publishPresenceFeed(Presence presence) {
        long nowMillis = System.currentTimeMillis();
        if (nowMillis - lastFeedPublishMillis < 3_000L && presence != Presence.OFFLINE) {
            feedDirty = true;
            return;
        }
        lastFeedPublishMillis = nowMillis;
        feedDirty = false;
        List<UUID> friends = cachedFriendUuids;
        if (friends == null || friends.isEmpty()) {
            return;
        }
        boolean visible = hostingJoinable && settings.allowJoinWithoutInvite;
        backend.signals().publishPresenceTo(new ArrayList<>(friends), presence.name(), visible, visible ? hostingAddress : null,
                singlePlayer ? "single" : "", settings.showLastOnline ? backend.myOfflineSince() : 0L, !settings.showLastOnline);
    }

    private final Map<UUID, PresenceInfo> livePresence = new ConcurrentHashMap<>();

    private void onPresenceFeed(UUID friend, PresenceInfo info) {
        if (blockedUuids.contains(friend)) {
            return;
        }
        if (info == null) {
            livePresence.remove(friend);
            return;
        }
        livePresence.put(friend, info);
        UserRecord record = friendCache.get(friend);
        if (record == null) {
            return;
        }
        try {
            UserRecord updated = record.withLive(info);
            friendCache.put(friend, updated);
            trackFriendPresence(updated);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void trackFriendPresence(UserRecord record) {
        Presence nowPresence = record.effectivePresence(backend.signals().serverNowMillis(), PRESENCE_STALE_AFTER_MILLIS);
        Presence before;
        synchronized (lastFriendPresence) {
            before = lastFriendPresence.put(record.uuid(), nowPresence);
        }
        if (before == Presence.OFFLINE && nowPresence != Presence.OFFLINE) {
            notifyEvent(UserSettings.NotificationType.FRIEND_ONLINE, record.uuid(), record.username(), "just came online");
        }
    }

    public long serverNowMillis() {
        return backend.signals().serverNowMillis();
    }

    private void notifyPartyMembers(PartyInfo party) {
        if (party == null) {
            return;
        }
        UUID me = PlayerIdentity.localUuid();
        List<UUID> others = new ArrayList<>();
        for (UUID member : party.members()) {
            if (!member.equals(me)) {
                others.add(member);
            }
        }
        backend.signals().bumpAll(others, "party");
    }

    private void notifyPartyChat(PartyInfo party) {
        if (party == null) {
            return;
        }
        UUID me = PlayerIdentity.localUuid();
        List<UUID> others = new ArrayList<>();
        for (UUID member : party.members()) {
            if (!member.equals(me)) {
                others.add(member);
            }
        }
        backend.signals().bumpAll(others, "chat");
    }

    private void scheduledPoll() {
        long now = System.currentTimeMillis();
        if (now - lastPollStartMillis < currentPollIntervalMillis(now)) {
            return;
        }
        lastPollStartMillis = now;
        pollSafely(false);
    }

    private boolean isActiveTier(long now) {
        return socialScreenOpen || lockTarget != LockTarget.NONE || now - lastActivityMillis < ACTIVITY_WINDOW_MILLIS;
    }

    private long currentPollIntervalMillis(long now) {
        if (isActiveTier(now)) {
            return POLL_ACTIVE_MILLIS;
        }
        boolean windowInForeground;
        try {
            windowInForeground = Platform.get().isWindowActive();
        } catch (RuntimeException e) {
            windowInForeground = true;
        }
        return windowInForeground ? POLL_PLAYING_MILLIS : POLL_BACKGROUND_MILLIS;
    }

    public void setSocialScreenOpen(boolean open) {
        socialScreenOpen = open;
        if (open) {
            lastFriendsRefreshMillis = 0L;
            lastRequestsRefreshMillis = 0L;
            lastPartyStateRefreshMillis = 0L;
            lastPollStartMillis = 0L;
        }
    }

    private void pollSafely(boolean signaled) {
        try {
            if (!PlayerIdentity.isReady()) {
                return;
            }
            if (!badgesLoaded) {
                loadBadges();
                badgesLoaded = true;
            }
            if (!firstPollDone || now0() - lastBanCheckMillis > 1_800_000L) {
                lastBanCheckMillis = now0();
                boolean wasBanned = banned;
                banned = backend.signals().isBanned();
                if (banned && !wasBanned) {
                    Platform.get().toast("Banned", "You have been banned from Hearth.");
                    tellSelf("\u00a7cYou have been banned from Hearth.");
                }
            }
            if (banned) {
                return;
            }
            if (feedDirty && System.currentTimeMillis() - lastFeedPublishMillis >= 3_000L) {
                notifyFriends();
            }
            if (!registered) {
                backend.ensureRegistered();
                applyPresenceOptions();
                backend.setPresence(allowedPresence(Presence.valueOf(LocalKeyStore.get().presence())));
                lastHeartbeatMillis = System.currentTimeMillis();
                registered = true;
            }
            if (!settingsLoaded) {
                loadSettings();
                settingsLoaded = true;
            }
            if (!firstPollDone || now0() - lastBlocksRefreshMillis > 1_800_000L) {
                lastBlocksRefreshMillis = now0();
                refreshBlocks();
            }
            refreshParentalIfDue();
            checkForUpdateIfDue();
            deliverOutbox();

            if (System.currentTimeMillis() - lastHeartbeatMillis > HEARTBEAT_INTERVAL_MILLIS) {
                applyPresenceOptions();
                backend.heartbeat(allowedPresence(Presence.valueOf(LocalKeyStore.get().presence())));
                notifyFriends();
                lastHeartbeatMillis = System.currentTimeMillis();
            }

            long now = System.currentTimeMillis();
            boolean active = isActiveTier(now);
            boolean first = !firstPollDone;

            boolean streaming = backend.signals().isConnected();
            Set<String> kinds = new HashSet<>();
            kinds.addAll(pendingKinds);
            pendingKinds.removeAll(kinds);
            boolean live = caldoris.hearth.backend.RealtimeSignals.isConfigured();
            if (live && !streaming) {
                kinds.addAll(backend.signals().pollChangedKinds());
            }
            boolean all = first || kinds.contains("*") || !live || now - lastFullCheckMillis > 1_800_000L;
            if (all) {
                lastFullCheckMillis = now;
            }
            if (all || !kinds.isEmpty()) {
                lastActivityMillis = now;
            }

            boolean dm = all || kinds.contains("dm");
            boolean social = all || kinds.contains("social");
            boolean friendsChanged = all || kinds.contains("friends");
            boolean partyChanged = all || kinds.contains("party");
            if (social && !all && now - lastSocialLaneMillis < 4_000L) {
                pendingKinds.add("social");
                social = false;
            }
            if (friendsChanged && !all && now - lastFriendsLaneMillis < 8_000L) {
                pendingKinds.add("friends");
                friendsChanged = false;
            }
            if (partyChanged && !all && now - lastPartyLaneMillis < 4_000L) {
                pendingKinds.add("party");
                partyChanged = false;
            }
            if (social) {
                lastSocialLaneMillis = now;
            }
            if (friendsChanged) {
                lastFriendsLaneMillis = now;
            }
            if (partyChanged) {
                lastPartyLaneMillis = now;
            }

            if (kinds.contains("parental")) {
                lastParentalRefreshMillis = 0L;
            }
            if (all || kinds.contains("archive")) {
                historySync.pullSoon();
            }
            if (all || kinds.contains("joinfail")) {
                checkJoinFailures();
            }

            boolean newDirect = dm && pollDirectMessages();

            if (friendsChanged || social) {
                refreshFriends(friendsChanged || first, friendsChanged || first);
            }

            if (partyChanged) {
                lastPartyStateRefreshMillis = now;
                refreshCurrentParty();
                groupChats.refreshGroupList(true);
            }

            if (social) {
                lastRequestsRefreshMillis = now;
                refreshIncomingRequests();
                refreshOutgoingRequests();
                refreshIncomingPartyInvites();
                pollGameInvites();
                if (all || kinds.contains("social")) {
                    groupChats.refreshGroupList(true);
                }
            }

            if (all || kinds.contains("chat") || !live) {
                lastPartyChatPollMillis = now;
                pollPartyMessagesIfAny();
                groupChats.pollAll(all);
            }
            firstPollDone = true;
            consecutiveFailures = 0;
            lastShownProblem = "";
        } catch (MinecraftLogin.LoginVerificationException e) {
            logBackgroundProblem("Minecraft login check failed", e);
            if (!loginFailureShown && Platform.get().inWorld()) {
                loginFailureShown = true;
                showServerProblem();
            }
        } catch (Exception e) {
            logBackgroundProblem("Background sync error", e);
            consecutiveFailures++;
            if (consecutiveFailures >= 3 && Platform.get().inWorld()) {
                String shown = describeError(e);
                if (!shown.equals(lastShownProblem)) {
                    lastShownProblem = shown;
                    showServerProblem();
                }
            }
        }
    }

    private String lastLoggedProblem = "";
    private long lastLoggedProblemMillis = 0L;
    private int consecutiveFailures = 0;
    private String lastShownProblem = "";

    private final Map<String, java.util.ArrayDeque<Long>> rateWindows = new ConcurrentHashMap<>();

    private boolean rateAllowed(String kind, int max, long windowMillis) {
        long now = System.currentTimeMillis();
        java.util.ArrayDeque<Long> window = rateWindows.computeIfAbsent(kind, k -> new java.util.ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > windowMillis) {
                window.pollFirst();
            }
            if (window.size() >= max) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    private boolean rateOk(String kind, int max, long windowMillis) {
        if (rateAllowed(kind, max, windowMillis)) {
            return true;
        }
        runOnClientThread(() -> Platform.get().toast("Slow down", "You're doing that too fast - wait a moment and try again."));
        return false;
    }

    private static long now0() {
        return System.currentTimeMillis();
    }

    private void logBackgroundProblem(String label, Exception e) {
        String message = label + ": " + e;
        long now = System.currentTimeMillis();
        if (message.equals(lastLoggedProblem) && now - lastLoggedProblemMillis < 300_000L) {
            return;
        }
        lastLoggedProblem = message;
        lastLoggedProblemMillis = now;
        System.err.println("[" + HearthConstants.MOD_NAME + "] " + message);
        if (e.getCause() != null) {
            System.err.println("[" + HearthConstants.MOD_NAME + "]   caused by: " + e.getCause());
        }
    }

    private void refreshFriends(boolean reloadFriendList, boolean refreshDocs) throws Exception {
        PartyInfo party = currentParty;
        long now = System.currentTimeMillis();
        if (reloadFriendList || cachedFriendUuids == null) {
            cachedFriendUuids = new ArrayList<>(backend.listFriends());
            friendListFetchedMillis = now;
            notifyFriends();
            Set<UUID> stillFriends = new HashSet<>(cachedFriendUuids);
            for (UUID cached : new ArrayList<>(friendCache.keySet())) {
                if (!stillFriends.contains(cached)) {
                    UserRecord gone = friendCache.remove(cached);
                    if (gone != null && lastChatMillis(cached) > 0) {
                        rememberOtherChat(gone);
                    }
                }
            }
        }
        boolean liveData = caldoris.hearth.backend.RealtimeSignals.isConfigured();
        Map<UUID, PresenceInfo> presences = liveData ? new HashMap<>(livePresence) : Compat.mapOf();
        for (UUID friendUuid : cachedFriendUuids) {
            UserRecord record = friendCache.get(friendUuid);
            Long fetchedAt = friendDocFetchedAt.get(friendUuid);
            if (record == null || !liveData || fetchedAt == null || refreshDocs) {
                record = backend.getUser(friendUuid);
                friendDocFetchedAt.put(friendUuid, now);
            }
            PresenceInfo live = presences.get(friendUuid);
            if (record != null && live != null) {
                try {
                    record = record.withLive(live);
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (record != null) {
                friendCache.put(friendUuid, record);
                if (record.publicKeyBase64() != null) {
                    publicKeyCache.put(friendUuid, CryptoBox.decodePublicKey(record.publicKeyBase64()));
                }

                trackFriendPresence(record);
            }
        }
        refreshOtherChatRecords(refreshDocs);
        friendsLoaded = true;
    }

    public boolean friendsLoaded() {
        return friendsLoaded;
    }

    private void announcePartyChanges(PartyInfo before, PartyInfo after, UUID me) {
        for (UUID member : after.members()) {
            if (!member.equals(me) && !before.members().contains(member)) {
                notifyEvent(UserSettings.NotificationType.PARTY_MEMBER_JOINED, member, "Guild", nameOf(member) + " joined the guild");
            }
        }
        for (UUID member : before.members()) {
            if (!member.equals(me) && !after.members().contains(member)) {
                notifyEvent(UserSettings.NotificationType.PARTY_MEMBER_LEFT, member, "Guild", nameOf(member) + " left the guild");
            }
        }
        boolean settingsChanged = before.inviteMode() != after.inviteMode();
        if (settingsChanged && !me.equals(after.leaderUuid())) {
            notifyEvent(UserSettings.NotificationType.PARTY_SETTINGS_CHANGED, after.leaderUuid(), "Guild",
                    nameOf(after.leaderUuid()) + " changed the guild settings");
        }
    }

    private void refreshCurrentParty() throws Exception {
        UUID me = PlayerIdentity.localUuid();

        if (currentParty == null) {
            UserRecord myRecord = backend.getUser(me);
            if (myRecord == null || myRecord.currentPartyId() == null) {
                return;
            }
            PartyInfo party = backend.getParty(myRecord.currentPartyId());
            if (party == null || !party.members().contains(me)) {
                backend.setCurrentParty(null);
                notifyEvent(UserSettings.NotificationType.PARTY_MEMBER_LEFT, null, "Guild", "You're no longer in your guild");
                return;
            }
            String savedKey = LocalKeyStore.get().partyKeyBase64(party.partyId());
            if (savedKey == null) {
                byte[] backedUp = backend.fetchPartyKeyBackup(party.partyId());
                if (backedUp == null) {
                    if (!warnedMissingPartyKey && Platform.get().inWorld()) {
                        warnedMissingPartyKey = true;
                        tellSelf("\u00a77This computer doesn't have your guild's chat key yet. Open Minecraft once on the computer you "
                                + "joined from, or leave and rejoin the guild.");
                    }
                    return;
                }
                savedKey = CryptoBox.encodeKey(backedUp);
                LocalKeyStore.get().savePartyKey(party.partyId(), savedKey);
            }
            byte[] partyKey = CryptoBox.decodeKey(savedKey);
            backend.restorePartyKey(party.partyId(), partyKey);
            try {
                if (!backend.hasPartyKeyBackup(party.partyId())) {
                    backend.backupPartyKey(party.partyId(), partyKey);
                }
            } catch (Exception ignored) {
            }
            currentParty = party;
            lastParentalRefreshMillis = 0L;
            initPartyCursors(party.partyId(), false);
            return;
        }

        PartyInfo latest = backend.getParty(currentParty.partyId());
        if (latest == null || !latest.members().contains(me)) {
            notifyEvent(UserSettings.NotificationType.PARTY_MEMBER_LEFT, null, "Guild", "You're no longer in your guild");
            forgetParty(currentParty.partyId());
            if (lockTarget == LockTarget.PARTY) {
                unlockChat();
            }
            currentParty = null;
            return;
        }
        announcePartyChanges(currentParty, latest, me);
        if (currentParty.canModerate(me) != latest.canModerate(me) || currentParty.isAdmin(me) != latest.isAdmin(me)
                || currentParty.canParent(me) != latest.canParent(me)) {
            lastParentalRefreshMillis = 0L;
        }
        currentParty = latest;
    }

    private void refreshIncomingRequests() throws Exception {
        List<FriendRequest> latest = new ArrayList<>();
        for (FriendRequest request : backend.listIncomingFriendRequests()) {
            if (blockedUuids.contains(request.fromUuid())) {
                backend.declineFriendRequest(request);
            } else if (allowsIncoming(settings.friendRequests, request.fromUuid())) {
                latest.add(request);
            }
        }
        int room = Math.max(0, MAX_PENDING_FRIEND_REQUESTS - outgoingRequests.size());
        if (latest.size() > room) {
            latest.sort(java.util.Comparator.comparingLong(FriendRequest::createdAtMillis));
            for (FriendRequest excess : new ArrayList<>(latest.subList(room, latest.size()))) {
                backend.declineFriendRequest(excess);
                latest.remove(excess);
            }
        }
        incomingRequests.clear();
        incomingRequests.addAll(latest);
        Set<String> currentRequestIds = new HashSet<>();
        for (FriendRequest request : latest) {
            currentRequestIds.add(request.requestId());
        }
        boolean changed = viewedFriendRequestIds.retainAll(currentRequestIds);
        changed |= notifiedFriendRequestIds.retainAll(currentRequestIds);

        for (FriendRequest request : latest) {
            seenIncomingRequestIds.add(request.requestId());
            if (notifiedFriendRequestIds.add(request.requestId())) {
                changed = true;
                notifyEvent(UserSettings.NotificationType.FRIEND_REQUEST, request.fromUuid(), request.fromUsername(), "Sent you a friend request");
            }
        }
        if (changed) {
            persistBadges();
        }
    }

    private void refreshOutgoingRequests() throws Exception {
        List<FriendRequest> latest = backend.listOutgoingFriendRequests();
        Map<UUID, String> latestByTarget = new LinkedHashMap<>();
        for (FriendRequest request : latest) {
            latestByTarget.put(request.toUuid(), request.toUsername());
        }

        for (Map.Entry<UUID, String> previouslyPending : new ArrayList<>(pendingOutgoingRequests.entrySet())) {
            if (!latestByTarget.containsKey(previouslyPending.getKey()) && friendCache.containsKey(previouslyPending.getKey())) {
                notifyEvent(UserSettings.NotificationType.FRIEND_ACCEPTED, previouslyPending.getKey(), previouslyPending.getValue(), "Accepted your friend request");
            }
        }

        boolean pendingChanged = !pendingOutgoingRequests.equals(latestByTarget);
        pendingOutgoingRequests.clear();
        pendingOutgoingRequests.putAll(latestByTarget);
        if (pendingChanged) {
            persistBadges();
        }
        outgoingRequests.clear();
        outgoingRequests.addAll(latest);
    }

    private void refreshIncomingPartyInvites() throws Exception {
        boolean invitesAnnounced = false;
        List<PartyInvite> latest = new ArrayList<>();
        for (PartyInvite invite : backend.listIncomingPartyInvites()) {
            if (blockedUuids.contains(invite.fromUuid())) {
                backend.declinePartyInvite(invite);
                continue;
            }
            if (invite.autoAccept() || allowsIncoming(settings.partyInvites, invite.fromUuid())) {
                latest.add(invite);
            }
        }

        for (PartyInvite invite : latest) {
            if (invite.autoAccept()) {
                try {
                    acceptPartyInviteInternal(invite);
                } catch (IOException e) {
                    backend.declinePartyInvite(invite);
                    notifyEvent(UserSettings.NotificationType.PARTY_INVITE, invite.fromUuid(), "Guild", describeError(e));
                }
                continue;
            }
            seenPartyInviteIds.add(invite.inviteId());
            if (notifiedPartyInviteIds.add(invite.inviteId())) {
                invitesAnnounced = true;
                notifyEvent(UserSettings.NotificationType.PARTY_INVITE, invite.fromUuid(), invite.fromUsername(),
                        invite.isGroup() ? "Invited you to the group chat " + invite.partyName() : "Invited you to their guild");
            }
        }

        incomingPartyInvites.clear();
        Set<String> currentInviteIds = new HashSet<>();
        for (PartyInvite invite : latest) {
            if (!invite.autoAccept()) {
                incomingPartyInvites.add(invite);
                currentInviteIds.add(invite.inviteId());
            }
        }
        boolean pruned = viewedPartyInviteIds.retainAll(currentInviteIds);
        pruned |= notifiedPartyInviteIds.retainAll(currentInviteIds);
        if (pruned || invitesAnnounced) {
            persistBadges();
        }
    }

    private void pollGameInvites() throws Exception {
        for (GameInvite invite : backend.pollIncomingGameInvites(publicKeyCache)) {
            if (!allowsIncoming(settings.gameInvites, invite.fromUuid())) {
                continue;
            }
            if (invite.joinAddress() != null && !Compat.isBlank(invite.joinAddress())) {
                receivedGameAddresses.put(invite.fromUuid(), new ReceivedAddress(invite.joinAddress(), System.currentTimeMillis()));
            }
            notifyEvent(UserSettings.NotificationType.GAME_INVITE, invite.fromUuid(), invite.fromUsername(),
                    "Invited you to join their game - Hearth menu to join");
        }
    }

    private boolean pollDirectMessages() throws Exception {
        List<IncomingDirectMessage> fetched = new ArrayList<>();
        List<String> notAllowed = new ArrayList<>();
        for (IncomingDirectMessage message : backend.fetchPendingDirectMessages(publicKeyCache)) {
            if (!blockedUuids.contains(message.fromUuid()) && allowsIncoming(settings.messages, message.fromUuid())) {
                fetched.add(message);
            } else {
                notAllowed.add(message.messageId());
            }
        }
        for (UUID changed : backend.takeChangedKeys()) {
            friendDocFetchedAt.remove(changed);
            otherChatRecords.remove(changed);
        }
        if (!notAllowed.isEmpty()) {
            runAsync(() -> backend.deleteDirectMessages(notAllowed), e -> {   });
        }
        List<DirectControl> controls = new ArrayList<>();
        List<IncomingDirectMessage> realMessages = new ArrayList<>();
        Set<String> allFetchedIds = new HashSet<>();
        for (IncomingDirectMessage message : fetched) {
            allFetchedIds.add(message.messageId());
            ChatPayload.Parsed parsed = ChatPayload.parse(message.plaintext());
            if (parsed.kind() == ChatPayload.Kind.MESSAGE) {
                ChatPayload.Reply reply = parsed.reply();
                ChatPayload.Image image = parsed.image();
                if (image != null) {
                    ChatImageStore.storeBase64(image.id(), image.base64());
                }
                realMessages.add(new IncomingDirectMessage(message.messageId(), message.fromUuid(), parsed.text(),
                        message.createdAtMillis(), parsed.id(), false,
                        reply == null ? null : reply.id(), reply == null ? null : reply.author(), reply == null ? null : reply.text(),
                        image == null ? null : image.id(), image == null ? 0 : image.width(), image == null ? 0 : image.height()));
            } else {
                controls.add(new DirectControl(message, parsed));
            }
        }
        fetched = realMessages;

        List<IncomingDirectMessage> fresh = new ArrayList<>();
        List<String> leftovers = new ArrayList<>();
        boolean persistNeeded = false;
        synchronized (pendingDirect) {
            Set<String> present = allFetchedIds;
            pendingDirect.keySet().retainAll(present);
            persistNeeded |= consumedDirectIds.retainAll(present);
            persistNeeded |= notifiedDirectIds.retainAll(present);
            for (IncomingDirectMessage message : fetched) {
                String id = message.messageId();
                if (consumedDirectIds.contains(id)) {
                    leftovers.add(id);
                } else if (!pendingDirect.containsKey(id)) {
                    pendingDirect.put(id, message);
                    fresh.add(message);
                }
            }
        }
        if (persistNeeded) {
            persistBadges();
        }
        if (!leftovers.isEmpty()) {
            runAsync(() -> backend.deleteDirectMessages(leftovers), e -> {   });
        }

        applyDirectControls(controls, fresh);

        for (IncomingDirectMessage message : fresh) {
            if (!isFriend(message.fromUuid())) {
                rememberOtherChat(message.fromUuid(), nameOf(message.fromUuid()));
            }
        }
        announceNewDirectMessages(fresh);

        Set<UUID> readNow = new HashSet<>();
        for (IncomingDirectMessage message : fresh) {
            UUID from = message.fromUuid();
            if (from.equals(openDirectChatUuid) || (lockTarget == LockTarget.DIRECT && from.equals(lockedFriendUuid))) {
                readNow.add(from);
            }
        }
        for (UUID friendUuid : readNow) {
            markDirectRead(friendUuid, false);
        }
        return !fresh.isEmpty();
    }

    private void applyDirectControls(List<DirectControl> controls, List<IncomingDirectMessage> fresh) {
        if (controls.isEmpty()) {
            return;
        }
        controls.sort((a, b) -> Long.compare(a.message().createdAtMillis(), b.message().createdAtMillis()));
        List<String> toDelete = new ArrayList<>();
        boolean changed = false;
        for (DirectControl control : controls) {
            String firebaseId = control.message().messageId();
            toDelete.add(firebaseId);
            if (!consumedDirectIds.add(firebaseId)) {
                continue;
            }
            changed = true;
            UUID from = control.message().fromUuid();
            ChatPayload.Parsed parsed = control.parsed();
            String target = parsed.refId();
            switch (parsed.kind()) {
                case EDIT: {
                    boolean handled = false;
                    synchronized (pendingDirect) {
                        for (Map.Entry<String, IncomingDirectMessage> entry : pendingDirect.entrySet()) {
                            IncomingDirectMessage pending = entry.getValue();
                            if (pending.fromUuid().equals(from) && target != null && target.equals(pending.chatId())) {
                                IncomingDirectMessage updated = pending.withText(parsed.text(), true);
                                entry.setValue(updated);
                                fresh.replaceAll(f -> f.messageId().equals(pending.messageId()) ? updated : f);
                                handled = true;
                                break;
                            }
                        }
                    }
                    if (!handled) {
                        transcriptStore.editDirectLine(from, target, line -> line.outgoing() ? line : line.withText(parsed.text(), true));
                    }
                } break;
                case DELETE: {
                    boolean handled = false;
                    synchronized (pendingDirect) {
                        for (IncomingDirectMessage pending : new ArrayList<>(pendingDirect.values())) {
                            if (pending.fromUuid().equals(from) && target != null && target.equals(pending.chatId())) {
                                pendingDirect.remove(pending.messageId());
                                fresh.removeIf(f -> f.messageId().equals(pending.messageId()));
                                consumedDirectIds.add(pending.messageId());
                                toDelete.add(pending.messageId());
                                handled = true;
                                break;
                            }
                        }
                    }
                    if (!handled) {
                        transcriptStore.removeDirectLine(from, target, false);
                    }
                } break;
                case READ: {
                    if (target != null) {
                        seenByThem.put(from, target);
                    }
                } break;
                case CHUNK: {
                    if (parsed.image() != null) {
                        ChatImageStore.storeChunk(target, parsed.image().width(), parsed.image().height(), parsed.text());
                    }
                } break;
                case PIN: {
                    boolean on = "1".equals(parsed.text());
                    long at = control.message().createdAtMillis();
                    String by = friendUsername(from);
                    boolean applied = transcriptStore.editDirectLine(from, target, line -> line.withPin(on ? at : 0L, on ? by : null));
                    if (!applied && target != null) {
                        if (on) {
                            pendingPinAt.put(target, new long[]{at});
                            pendingPinBy.put(target, by);
                        } else {
                            pendingPinAt.remove(target);
                            pendingPinBy.remove(target);
                        }
                    }
                } break;
                case PURGE: {
                    transcriptStore.removeDirectLinesFrom(from, false);
                    synchronized (pendingDirect) {
                        for (IncomingDirectMessage pending : new ArrayList<>(pendingDirect.values())) {
                            if (pending.fromUuid().equals(from)) {
                                pendingDirect.remove(pending.messageId());
                                consumedDirectIds.add(pending.messageId());
                                toDelete.add(pending.messageId());
                            }
                        }
                    }
                    fresh.removeIf(f -> f.fromUuid().equals(from));
                    seenByThem.remove(from);
                } break;
                default: {
                } break;
            }
        }
        if (changed) {
            persistBadges();
        }
        runAsync(() -> backend.deleteDirectMessages(toDelete), e -> {   });
    }

    private void announceNewDirectMessages(List<IncomingDirectMessage> fresh) {
        Map<UUID, List<IncomingDirectMessage>> bySender = new LinkedHashMap<>();
        boolean changed = false;
        boolean wanted = settings.notificationEnabled(UserSettings.NotificationType.DIRECT_MESSAGE);
        for (IncomingDirectMessage message : fresh) {
            if (!notifiedDirectIds.add(message.messageId())) {
                continue;
            }
            changed = true;
            lastDirectMessageSender = message.fromUuid();
            if (wanted) {
                bySender.computeIfAbsent(message.fromUuid(), k -> new ArrayList<>()).add(message);
            }
        }
        if (changed) {
            persistBadges();
        }
        for (Map.Entry<UUID, List<IncomingDirectMessage>> entry : bySender.entrySet()) {
            UUID senderUuid = entry.getKey();
            String senderName = friendUsername(senderUuid);
            List<IncomingDirectMessage> list = entry.getValue();
            if (list.size() <= 3) {
                boolean first = true;
                for (IncomingDirectMessage message : list) {
                    String shown = filtered(message.plaintext());
                    String hint = replyHintShown.add(senderUuid) ? "\u00a77 (reply with /hearth reply <message>)" : null;
                    deliver(UserSettings.NotificationType.DIRECT_MESSAGE, senderUuid,
                            directLine(true, senderUuid, senderName, shown, hint),
                            senderName, shown, first);
                    first = false;
                }
            } else {
                String summary = list.size() + " new messages";
                deliver(UserSettings.NotificationType.DIRECT_MESSAGE, senderUuid,
                        directLine(true, senderUuid, senderName, "\u00a77" + summary + " - click here to read them.", null),
                        senderName, summary, true);
            }
        }
    }

    private void markDirectRead(UUID friendUuid, boolean showDivider) {
        List<IncomingDirectMessage> toRead = new ArrayList<>();
        synchronized (pendingDirect) {
            for (IncomingDirectMessage message : pendingDirect.values()) {
                if (message.fromUuid().equals(friendUuid)) {
                    toRead.add(message);
                }
            }
            for (IncomingDirectMessage message : toRead) {
                pendingDirect.remove(message.messageId());
            }
        }
        if (toRead.isEmpty()) {
            return;
        }
        toRead.sort((a, b) -> Long.compare(a.createdAtMillis(), b.createdAtMillis()));
        String senderName = friendUsername(friendUuid);
        List<String> ids = new ArrayList<>();
        String lastChatId = null;
        for (IncomingDirectMessage message : toRead) {
            long[] pinAt = message.chatId() == null ? null : pendingPinAt.remove(message.chatId());
            String pinBy = message.chatId() == null ? null : pendingPinBy.remove(message.chatId());
            transcriptStore.appendDirect(friendUuid, new TranscriptLine(false, senderName, message.plaintext(),
                    message.createdAtMillis(), message.chatId(), message.edited(), friendUuid.toString(),
                    message.replyId(), message.replyAuthor(), message.replyText(),
                    pinAt == null ? 0L : pinAt[0], pinBy, message.imageId(), message.imageW(), message.imageH()));
            consumedDirectIds.add(message.messageId());
            ids.add(message.messageId());
            if (message.chatId() != null) {
                lastChatId = message.chatId();
            }
        }
        if (showDivider) {
            unreadDividers.put(friendUuid, toRead.get(0).createdAtMillis());
        }
        persistBadges();
        runAsync(() -> backend.deleteDirectMessages(ids), e -> {   });
        if (lastChatId != null) {
            sendControl(friendUuid, ChatPayload.read(ChatPayload.newId(), lastChatId));
        }
    }

    private void pollPartyMessagesIfAny() throws Exception {
        PartyInfo party = currentParty;
        UUID me = PlayerIdentity.localUuid();
        if (party == null || !party.members().contains(me) || !party.partyId().equals(partyCursorPartyId)) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastPartyMarkerSyncMillis > PARTY_MARKER_SYNC_MILLIS) {
            lastPartyMarkerSyncMillis = now;
            long marker = backend.partyReadMarker(party.partyId());
            if (marker > partyReadMillis) {
                partyReadMillis = marker;
                partyNotifiedMillis = Math.max(partyNotifiedMillis, marker);
                partyAppendedMillis = Math.max(partyAppendedMillis, marker);
                persistBadges();
            }
        }

        List<IncomingPartyMessage> messages = backend.pollPartyMessagesSince(party.partyId(),
                Math.max(partyReadMillis, partyFetchCursorMillis - 10_000L));
        long latest = Math.max(partyReadMillis, partyFetchCursorMillis);
        synchronized (pendingParty) {
            for (IncomingPartyMessage message : messages) {
                latest = Math.max(latest, message.createdAtMillis());
                addToPartyLog(party.partyId(), message.messageId(), message.fromUuid(), message.plaintext(), message.createdAtMillis());
                if (!seenPartyMessageIds.add(message.messageId())) {
                    continue;
                }
                ChatPayload.Parsed parsed = ChatPayload.parse(message.plaintext());
                if (parsed.kind() != ChatPayload.Kind.MESSAGE) {
                    continue;
                }
                if (!message.fromUuid().equals(me) && message.createdAtMillis() > partyReadMillis) {
                    pendingParty.add(new IncomingPartyMessage(message.messageId(), message.partyId(), message.fromUuid(),
                            parsed.text(), message.createdAtMillis()));
                }
            }
            pendingParty.removeIf(message -> message.createdAtMillis() <= partyReadMillis);
        }
        partyFetchCursorMillis = latest;
        partyLatestFetchedMillis = latest;
        List<IncomingPartyMessage> fromOthers;
        synchronized (pendingParty) {
            fromOthers = new ArrayList<>(pendingParty);
        }

        List<IncomingPartyMessage> toAnnounce = new ArrayList<>();
        for (IncomingPartyMessage message : fromOthers) {
            if (message.createdAtMillis() > partyNotifiedMillis) {
                toAnnounce.add(message);
            }
        }
        if (!toAnnounce.isEmpty()) {
            for (IncomingPartyMessage message : toAnnounce) {
                partyNotifiedMillis = Math.max(partyNotifiedMillis, message.createdAtMillis());
            }
            persistBadges();
            announceNewPartyMessages(toAnnounce);
        }

        if (partyChatOpen || lockTarget == LockTarget.PARTY) {
            markPartyRead(false);
        }
    }

    private void announceNewPartyMessages(List<IncomingPartyMessage> allNew) {
        List<IncomingPartyMessage> toAnnounce = new ArrayList<>();
        for (IncomingPartyMessage message : allNew) {
            if (!blockedUuids.contains(message.fromUuid())) {
                toAnnounce.add(message);
            }
        }
        if (toAnnounce.isEmpty()) {
            return;
        }
        if (toAnnounce.size() <= 3) {
            boolean first = true;
            for (IncomingPartyMessage message : toAnnounce) {
                String senderName = friendUsername(message.fromUuid());
                String shown = filtered(message.plaintext());
                deliver(UserSettings.NotificationType.PARTY_MESSAGE, message.fromUuid(), guildLine(senderName, shown),
                        "Guild: " + senderName, shown, first);
                first = false;
            }
        } else {
            String summary = toAnnounce.size() + " new guild messages";
            deliver(UserSettings.NotificationType.PARTY_MESSAGE, null,
                    guildLine("\u00a77" + summary, "open the Hearth menu to read them."),
                    "Guild", summary, true);
        }
    }

    private void markPartyRead(boolean showDivider) {
        PartyInfo party = currentParty;
        if (party == null || !party.partyId().equals(partyCursorPartyId)) {
            return;
        }
        List<IncomingPartyMessage> toRead;
        synchronized (pendingParty) {
            toRead = new ArrayList<>(pendingParty);
            pendingParty.clear();
        }
        if (showDivider && !toRead.isEmpty()) {
            long first = Long.MAX_VALUE;
            for (IncomingPartyMessage message : toRead) {
                first = Math.min(first, message.createdAtMillis());
            }
            partyUnreadDividerMillis = first;
        }
        long readUpTo = Math.max(partyReadMillis, partyLatestFetchedMillis);
        partyAppendedMillis = Math.max(partyAppendedMillis, readUpTo);
        partyNotifiedMillis = Math.max(partyNotifiedMillis, readUpTo);
        boolean advanced = readUpTo > partyReadMillis;
        partyReadMillis = readUpTo;
        if (!toRead.isEmpty() || advanced) {
            persistBadges();
            String partyId = party.partyId();
            long marker = readUpTo;
            runAsync(() -> backend.savePartyReadMarker(partyId, marker), e -> {   });
        }
    }

    private void addToPartyLog(String partyId, String messageId, UUID from, String rawPlaintext, long atMillis) {
        ChatPayload.Parsed parsed = ChatPayload.parse(rawPlaintext);
        if (parsed.kind() == ChatPayload.Kind.CHUNK) {
            if (parsed.image() != null) {
                ChatImageStore.storeChunk(parsed.refId(), parsed.image().width(), parsed.image().height(), parsed.text());
            }
            synchronized (partyLog) {
                partyLogIds.add(messageId);
            }
            return;
        }
        if (parsed.image() != null) {
            ChatImageStore.storeBase64(parsed.image().id(), parsed.image().base64());
            parsed = new ChatPayload.Parsed(parsed.kind(), parsed.id(), parsed.refId(), parsed.text(), parsed.reply(),
                    new ChatPayload.Image(parsed.image().id(), parsed.image().width(), parsed.image().height(), null));
        }
        String author = from.equals(PlayerIdentity.localUuid()) ? PlayerIdentity.localUsername() : null;
        if (author == null) {
            synchronized (partyLog) {
                author = partyAuthorNames.get(from);
            }
            if (author == null) {
                author = nameOf(from);
            }
        }
        synchronized (partyLog) {
            if (!partyId.equals(partyLogPartyId) || !partyLogIds.add(messageId)) {
                return;
            }
            partyAuthorNames.put(from, author);
            int index = partyRaw.size();
            while (index > 0 && partyRaw.get(index - 1).atMillis() > atMillis) {
                index--;
            }
            partyRaw.add(index, new RawPartyMessage(messageId, from, parsed, atMillis));
            rebuildPartyLog();
        }
    }

    private void rebuildPartyLog() {
        UUID me = PlayerIdentity.localUuid();
        Map<String, TranscriptLine> lines = new LinkedHashMap<>();
        for (RawPartyMessage raw : partyRaw) {
            ChatPayload.Parsed parsed = raw.parsed();
            String author = partyAuthorNames.getOrDefault(raw.from(), "Unknown");
            switch (parsed.kind()) {
                case MESSAGE: {
                    ChatPayload.Reply reply = parsed.reply();
                    ChatPayload.Image image = parsed.image();
                    lines.put(parsed.id() != null ? parsed.id() : "legacy:" + raw.messageId(),
                            new TranscriptLine(raw.from().equals(me), author, parsed.text(), raw.atMillis(),
                                    parsed.id(), false, raw.from().toString(),
                                    reply == null ? null : reply.id(), reply == null ? null : reply.author(),
                                    reply == null ? null : reply.text(), 0L, null,
                                    image == null ? null : image.id(), image == null ? 0 : image.width(), image == null ? 0 : image.height()));
                } break;
                case EDIT: {
                    TranscriptLine existing = parsed.refId() == null ? null : lines.get(parsed.refId());
                    if (existing != null && raw.from().toString().equals(existing.authorUuid())) {
                        lines.put(parsed.refId(), existing.withText(parsed.text(), true));
                    }
                } break;
                case DELETE: {
                    TranscriptLine existing = parsed.refId() == null ? null : lines.get(parsed.refId());
                    if (existing != null && raw.from().toString().equals(existing.authorUuid())) {
                        lines.remove(parsed.refId());
                    }
                } break;
                case PIN: {
                    TranscriptLine existing = parsed.refId() == null ? null : lines.get(parsed.refId());
                    if (existing != null) {
                        boolean on = "1".equals(parsed.text());
                        lines.put(parsed.refId(), existing.withPin(on ? raw.atMillis() : 0L, on ? author : null));
                    }
                } break;
                default: {
                } break;
            }
        }
        partyLog.clear();
        partyLog.addAll(lines.values());
    }

    private void loadPartyLog(String partyId) {
        synchronized (partyLog) {
            partyLog.clear();
            partyRaw.clear();
            partyLogIds.clear();
            partyLogPartyId = partyId;
        }
        try {
            for (IncomingPartyMessage message : backend.pollPartyMessagesSince(partyId, 0L)) {
                addToPartyLog(partyId, message.messageId(), message.fromUuid(), message.plaintext(), message.createdAtMillis());
            }
        } catch (Exception e) {
            System.err.println("[" + HearthConstants.MOD_NAME + "] Could not load the guild chat history: " + e);
        }
    }

    private void initPartyCursors(String partyId, boolean brandNew) {
        long transcriptLatest = 0L;
        long now = System.currentTimeMillis();
        long marker = -1L;
        if (!brandNew) {
            try {
                marker = backend.partyReadMarker(partyId);
            } catch (Exception ignored) {
            }
        }
        long initialRead = brandNew ? now : (marker >= 0 ? marker : (transcriptLatest > 0 ? transcriptLatest : now));
        boolean sameParty = partyId.equals(partyCursorPartyId);
        synchronized (pendingParty) {
            pendingParty.clear();
        }
        partyCursorPartyId = partyId;
        partyReadMillis = initialRead;
        partyNotifiedMillis = Math.max(initialRead, sameParty ? partyNotifiedMillis : 0L);
        partyAppendedMillis = Math.max(Math.max(initialRead, transcriptLatest), sameParty ? partyAppendedMillis : 0L);
        partyLatestFetchedMillis = initialRead;
        partyFetchCursorMillis = initialRead;
        seenPartyMessageIds.clear();
        lastPartyMarkerSyncMillis = now;
        persistBadges();
        if (marker < 0) {
            try {
                backend.savePartyReadMarker(partyId, initialRead);
            } catch (Exception ignored) {
            }
        }
        loadPartyLog(partyId);
    }

    private void forgetParty(String partyId) {
        LocalKeyStore.get().removePartyKey(partyId);
        synchronized (pendingParty) {
            pendingParty.clear();
        }
        partyCursorPartyId = null;
        synchronized (partyLog) {
            partyLog.clear();
            partyRaw.clear();
            partyLogIds.clear();
            partyLogPartyId = null;
        }
        persistBadges();
        try {
            backend.deletePartyKeyBackup(partyId);
            backend.deletePartyReadMarker(partyId);
        } catch (Exception ignored) {
        }
    }

    public String friendUsername(UUID uuid) {
        UserRecord record = friendCache.get(uuid);
        if (record != null) {
            return record.username();
        }
        synchronized (otherChats) {
            String other = otherChats.get(uuid);
            if (other != null) {
                return other;
            }
        }
        UserRecord known = otherChatRecords.get(uuid);
        return known != null ? known.username() : uuid.toString().substring(0, 8);
    }

    private String nameOf(UUID uuid) {
        UserRecord record = recordFor(uuid);
        return record != null ? record.username() : friendUsername(uuid);
    }

    private void runOnClientThread(Runnable runnable) {
        Platform.get().runOnClientThread(runnable);
    }

    private void runAsync(ThrowingRunnable task, Consumer<Exception> onError) {
        executor.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                onError.accept(e);
            }
        });
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    public List<GroupChats.GroupView> groupViews() {
        return groupChats == null ? new ArrayList<>() : groupChats.groups();
    }

    public List<UserRecord> friendsSnapshot() {
        List<UserRecord> list = new ArrayList<>(friendCache.values());
        Map<UUID, Long> recency = new HashMap<>();
        for (UserRecord friend : list) {
            recency.put(friend.uuid(), lastChatMillis(friend.uuid()));
        }
        list.sort(java.util.Comparator.<UserRecord>comparingLong(friend -> -recency.get(friend.uuid()))
                .thenComparing(friend -> String.valueOf(friend.username()).toLowerCase()));
        return list;
    }

    public static final class ChatEntry {
        private final UUID uuid;
        private final String name;
        private final boolean friend;

        public ChatEntry(UUID uuid, String name, boolean friend) {
            this.uuid = uuid;
            this.name = name;
            this.friend = friend;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }

        public boolean friend() { return friend; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChatEntry)) return false;
            ChatEntry that = (ChatEntry) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name) && friend == that.friend;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name, friend });
        }

        @Override
        public String toString() {
            return "ChatEntry[" + "uuid=" + uuid + ", " + "name=" + name + ", " + "friend=" + friend + "]";
        }
    }

    public List<ChatEntry> allChats() {
        Map<UUID, ChatEntry> entries = new LinkedHashMap<>();
        for (UserRecord friend : friendCache.values()) {
            if (lastChatMillis(friend.uuid()) > closedChats.getOrDefault(friend.uuid(), 0L)) {
                entries.put(friend.uuid(), new ChatEntry(friend.uuid(), friend.username(), true));
            }
        }
        for (OtherChat chat : otherChats()) {
            entries.putIfAbsent(chat.uuid(), new ChatEntry(chat.uuid(), chat.name(), false));
        }
        Map<UUID, Long> recency = new HashMap<>();
        for (UUID uuid : entries.keySet()) {
            recency.put(uuid, lastChatMillis(uuid));
        }
        List<ChatEntry> list = new ArrayList<>(entries.values());
        list.sort(java.util.Comparator.<ChatEntry>comparingLong(entry -> -recency.get(entry.uuid())));
        return list;
    }

    private boolean policyAllowsQuietly(String policyName, UUID other) {
        UserSettings.Audience policy = UserSettings.Audience.parse(policyName, UserSettings.Audience.EVERYONE);
        if (policy == UserSettings.Audience.FRIENDS_OF_FRIENDS) {
            return isFriend(other) || mutualFriendCache.getOrDefault(other, true);
        }
        return inAudience(policy, other);
    }

    private UserRecord knownRecord(UUID uuid, UserRecord given) {
        if (given != null) {
            return given;
        }
        UserRecord friend = friendCache.get(uuid);
        return friend != null ? friend : otherChatRecords.get(uuid);
    }

    public boolean canMessage(UUID uuid, UserRecord record) {
        UserRecord r = knownRecord(uuid, record);
        return !blockedUuids.contains(uuid) && (r == null || policyAllowsQuietly(r.messagePolicy(), uuid));
    }

    public boolean canInviteToGame(UUID uuid, UserRecord record) {
        UserRecord r = knownRecord(uuid, record);
        return !blockedUuids.contains(uuid) && amIJoinable() && (r == null || policyAllowsQuietly(r.gameInvitePolicy(), uuid));
    }

    public boolean canInviteToParty(UUID uuid, UserRecord record) {
        PartyInfo party = currentParty;
        if (party != null) {
            if (party.members().contains(uuid)) {
                return false;
            }
            if (!party.canInvite(PlayerIdentity.localUuid())) {
                return false;
            }
        }
        UserRecord r = knownRecord(uuid, record);
        return !blockedUuids.contains(uuid) && (r == null || policyAllowsQuietly(r.partyInvitePolicy(), uuid));
    }

    public long lastChatMillis(UUID uuid) {
        long latest = 0L;
        try {
            List<TranscriptLine> history = transcriptStore.directHistory(uuid);
            if (!history.isEmpty()) {
                latest = history.get(history.size() - 1).atMillis();
            }
        } catch (RuntimeException ignored) {
        }
        synchronized (pendingDirect) {
            for (IncomingDirectMessage message : pendingDirect.values()) {
                if (message.fromUuid().equals(uuid)) {
                    latest = Math.max(latest, message.createdAtMillis());
                }
            }
        }
        return latest;
    }

    public List<FriendRequest> incomingRequestsSnapshot() {
        return new ArrayList<>(incomingRequests);
    }

    public List<PartyInvite> incomingPartyInvitesSnapshot() {
        return new ArrayList<>(incomingPartyInvites);
    }

    public List<FriendRequest> outgoingRequestsSnapshot() {
        return new ArrayList<>(outgoingRequests);
    }

    public int unreadDirectCount(UUID friendUuid) {
        int count = 0;
        synchronized (pendingDirect) {
            for (IncomingDirectMessage message : pendingDirect.values()) {
                if (message.fromUuid().equals(friendUuid)) {
                    count++;
                }
            }
        }
        return count;
    }

    public int totalUnreadDirectCount() {
        synchronized (pendingDirect) {
            return pendingDirect.size();
        }
    }

    public int totalUnreadCount() {
        return totalUnreadDirectCount() + unreadPartyCount() + groupChats.unreadTotal();
    }

    public void markAllRead() {
        runAsync(() -> {
            List<UUID> senders = new ArrayList<>();
            synchronized (pendingDirect) {
                for (IncomingDirectMessage message : pendingDirect.values()) {
                    if (!senders.contains(message.fromUuid())) {
                        senders.add(message.fromUuid());
                    }
                }
            }
            for (UUID sender : senders) {
                markDirectRead(sender, true);
            }
            markPartyRead(true);
            groupChats.markAllRead();
            runOnClientThread(() -> { });
        }, e -> reportError("mark everything as read", e));
    }

    public int unreadPartyCount() {
        synchronized (pendingParty) {
            return pendingParty.size();
        }
    }

    public int unseenFriendRequestCount() {
        int count = 0;
        for (FriendRequest request : incomingRequests) {
            if (!viewedFriendRequestIds.contains(request.requestId())) {
                count++;
            }
        }
        return count;
    }

    public int unseenPartyInviteCount() {
        int count = 0;
        for (PartyInvite invite : incomingPartyInvites) {
            if (!viewedPartyInviteIds.contains(invite.inviteId())) {
                count++;
            }
        }
        return count;
    }

    public void markFriendRequestsViewed() {
        boolean changed = false;
        for (FriendRequest request : incomingRequests) {
            changed |= viewedFriendRequestIds.add(request.requestId());
        }
        if (changed) {
            persistBadges();
        }
    }

    public void setOpenChat(UUID directFriendUuid, boolean partyOpen) {
        UUID previous = openDirectChatUuid;
        if (previous != null && !previous.equals(directFriendUuid)) {
            unreadDividers.remove(previous);
        }
        if (!partyOpen) {
            partyUnreadDividerMillis = 0L;
        }
        openDirectChatUuid = directFriendUuid;
        partyChatOpen = partyOpen;
        if (directFriendUuid != null) {
            markDirectRead(directFriendUuid, true);
        }
        if (partyOpen) {
            markPartyRead(true);
        }
    }

    private void loadUuidMap(JsonObject state, String key, java.util.function.Consumer<Map.Entry<UUID, JsonElement>> into) {
        if (!state.has(key) || !state.get(key).isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : state.getAsJsonObject(key).entrySet()) {
            try {
                into.accept(new java.util.AbstractMap.SimpleImmutableEntry<>(UUID.fromString(entry.getKey()), entry.getValue()));
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void loadBadges() {
        try {
            JsonObject state = LocalKeyStore.get().badgeState();
            loadStringSet(state, "viewedFriendRequests", viewedFriendRequestIds);
            loadStringSet(state, "viewedPartyInvites", viewedPartyInviteIds);
            loadStringSet(state, "notifiedFriendRequests", notifiedFriendRequestIds);
            loadStringSet(state, "notifiedPartyInvites", notifiedPartyInviteIds);
            if (state.has("pendingOutgoing") && state.get("pendingOutgoing").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : state.getAsJsonObject("pendingOutgoing").entrySet()) {
                    try {
                        pendingOutgoingRequests.put(UUID.fromString(entry.getKey()), entry.getValue().getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            loadStringSet(state, "consumedDirect", consumedDirectIds);
            loadUuidMap(state, "seenByThem", entry -> seenByThem.put(entry.getKey(), entry.getValue().getAsString()));
            loadUuidMap(state, "closedChats", entry -> closedChats.put(entry.getKey(), entry.getValue().getAsLong()));
            loadStringSet(state, "notifiedDirect", notifiedDirectIds);
            if (state.has("otherChats") && state.get("otherChats").isJsonObject()) {
                synchronized (otherChats) {
                    for (Map.Entry<String, JsonElement> entry : state.getAsJsonObject("otherChats").entrySet()) {
                        try {
                            otherChats.put(UUID.fromString(entry.getKey()), entry.getValue().getAsString());
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
            }
            if (state.has("partyCursorId")) {
                partyCursorPartyId = state.get("partyCursorId").getAsString();
                partyNotifiedMillis = state.has("partyNotified") ? state.get("partyNotified").getAsLong() : 0L;
                partyAppendedMillis = state.has("partyAppended") ? state.get("partyAppended").getAsLong() : 0L;
            }
        } catch (Exception e) {
            System.err.println("[" + HearthConstants.MOD_NAME + "] Could not restore badge state: " + e);
        }
    }

    private static void loadStringSet(JsonObject state, String key, Set<String> into) {
        if (state.has(key) && state.get(key).isJsonArray()) {
            for (JsonElement element : state.getAsJsonArray(key)) {
                into.add(element.getAsString());
            }
        }
    }

    private static JsonArray toJsonArray(Set<String> values) {
        JsonArray array = new JsonArray();
        for (String value : values) {
            array.add(new com.google.gson.JsonPrimitive(value));
        }
        return array;
    }

    private synchronized void persistBadges() {
        try {
            JsonObject state = new JsonObject();
            state.add("viewedFriendRequests", toJsonArray(viewedFriendRequestIds));
            state.add("viewedPartyInvites", toJsonArray(viewedPartyInviteIds));
            state.add("notifiedFriendRequests", toJsonArray(notifiedFriendRequestIds));
            state.add("notifiedPartyInvites", toJsonArray(notifiedPartyInviteIds));
            JsonObject pending = new JsonObject();
            for (Map.Entry<UUID, String> entry : new ArrayList<>(pendingOutgoingRequests.entrySet())) {
                pending.addProperty(entry.getKey().toString(), entry.getValue());
            }
            state.add("pendingOutgoing", pending);
            state.add("consumedDirect", toJsonArray(consumedDirectIds));
            JsonObject seen = new JsonObject();
            for (Map.Entry<UUID, String> entry : new ArrayList<>(seenByThem.entrySet())) {
                seen.addProperty(entry.getKey().toString(), entry.getValue());
            }
            state.add("seenByThem", seen);
            JsonObject closed = new JsonObject();
            for (Map.Entry<UUID, Long> entry : new ArrayList<>(closedChats.entrySet())) {
                closed.addProperty(entry.getKey().toString(), entry.getValue());
            }
            state.add("closedChats", closed);
            state.add("notifiedDirect", toJsonArray(notifiedDirectIds));
            JsonObject others = new JsonObject();
            synchronized (otherChats) {
                for (Map.Entry<UUID, String> entry : otherChats.entrySet()) {
                    others.addProperty(entry.getKey().toString(), entry.getValue());
                }
            }
            state.add("otherChats", others);
            String cursorId = partyCursorPartyId;
            if (cursorId != null) {
                state.addProperty("partyCursorId", cursorId);
                state.addProperty("partyNotified", partyNotifiedMillis);
                state.addProperty("partyAppended", partyAppendedMillis);
            }
            LocalKeyStore.get().saveBadgeState(state);
        } catch (Exception e) {
        }
    }

    public void clearOpenChat() {
        openDirectChatUuid = null;
        partyChatOpen = false;
        menuView = MenuView.CLOSED;
    }

    public void setMenuView(MenuView view) {
        if (view.open() && !menuView.open()) {
            historySync.pullSoon();
        }
        menuView = view;
    }

    public PartyInfo currentParty() {
        return currentParty;
    }

    public List<TranscriptLine> directTranscript(UUID friendUuid) {
        List<TranscriptLine> lines = new ArrayList<>(transcriptStore.directHistory(friendUuid));
        synchronized (pendingDirectLines) {
            lines.addAll(pendingDirectLines.getOrDefault(friendUuid, Compat.listOf()));
        }
        return lines;
    }

    public boolean isPendingSend(String id) {
        return id != null && pendingSendIds.contains(id);
    }

    public int pendingSendHash() {
        return pendingSendIds.hashCode();
    }

    private void addPending(UUID friendUuid, TranscriptLine line) {
        pendingSendIds.add(line.id());
        if (friendUuid == null) {
            synchronized (pendingPartyLines) {
                pendingPartyLines.add(line);
            }
        } else {
            synchronized (pendingDirectLines) {
                pendingDirectLines.computeIfAbsent(friendUuid, k -> new ArrayList<>()).add(line);
            }
        }
    }

    private void removePending(UUID friendUuid, String id) {
        pendingSendIds.remove(id);
        if (friendUuid == null) {
            synchronized (pendingPartyLines) {
                pendingPartyLines.removeIf(l -> id.equals(l.id()));
            }
        } else {
            synchronized (pendingDirectLines) {
                List<TranscriptLine> list = pendingDirectLines.get(friendUuid);
                if (list != null) {
                    list.removeIf(l -> id.equals(l.id()));
                }
            }
        }
    }

    private static String pendingText(String message, Path imageFile) {
        if (imageFile == null) {
            return message;
        }
        String name = imageFile.getFileName().toString();
        return Compat.isBlank(message) ? name : message + "\n" + name;
    }

    public List<TranscriptLine> partyTranscript() {
        PartyInfo party = currentParty;
        if (party == null) {
            return Compat.listOf();
        }
        List<TranscriptLine> lines;
        synchronized (partyLog) {
            lines = party.partyId().equals(partyLogPartyId) ? new ArrayList<>(partyLog) : new ArrayList<>();
        }
        if (!lines.isEmpty() || party.partyId().equals(partyLogPartyId)) {
            synchronized (pendingPartyLines) {
                lines.addAll(pendingPartyLines);
            }
        }
        lines.removeIf(line -> line.authorUuid() != null && !line.outgoing() && blockedUuids.stream().anyMatch(b -> b.toString().equals(line.authorUuid())));
        return lines;
    }

    public LockTarget lockTarget() {
        return lockTarget;
    }

    public UUID lockedFriendUuid() {
        return lockedFriendUuid;
    }

    public String lockedGroupId() {
        return lockedGroupId;
    }

    public static final class ChatTarget {
        private final LockTarget kind;
        private final UUID friend;
        private final String groupId;
        private final String label;

        ChatTarget(LockTarget kind, UUID friend, String groupId, String label) {
            this.kind = kind;
            this.friend = friend;
            this.groupId = groupId;
            this.label = label;
        }

        public LockTarget kind() { return kind; }

        public String label() { return label; }
    }

    public static final class ChatTab {
        public enum Kind {CONFIGURE, HEARTH, SERVER, GUILD, FRIEND, GROUP}

        private final Kind kind;
        private final String label;
        private final ChatTarget target;
        private final boolean active;
        private final boolean unread;

        ChatTab(Kind kind, String label, ChatTarget target, boolean active, boolean unread) {
            this.kind = kind;
            this.label = label;
            this.target = target;
            this.active = active;
            this.unread = unread;
        }

        public Kind kind() { return kind; }

        public String label() { return label; }

        public boolean active() { return active; }

        public boolean unread() { return unread; }
    }

    public static final class TabChoice {
        private final String key;
        private final String label;
        private final boolean enabled;

        TabChoice(String key, String label, boolean enabled) {
            this.key = key;
            this.label = label;
            this.enabled = enabled;
        }

        public String key() { return key; }

        public String label() { return label; }

        public boolean enabled() { return enabled; }
    }

    public List<ChatTab> chatTabs() {
        ensureFirstFriendTab();
        List<ChatTab> list = new ArrayList<>();
        list.add(new ChatTab(ChatTab.Kind.CONFIGURE, "Configure buttons", null, false, false));
        list.add(new ChatTab(ChatTab.Kind.HEARTH, "Hearth", null, false, false));
        list.add(new ChatTab(ChatTab.Kind.SERVER, "Server chat", new ChatTarget(LockTarget.NONE, null, null, "Server chat"),
                lockTarget == LockTarget.NONE, false));
        list.add(new ChatTab(ChatTab.Kind.GUILD, "Guild chat", new ChatTarget(LockTarget.PARTY, null, null, "Guild chat"),
                lockTarget == LockTarget.PARTY, currentParty != null && unreadPartyCount() > 0));
        for (String key : settings.chatTabs) {
            ChatTab tab = tabForKey(key);
            if (tab != null) {
                list.add(tab);
            }
        }
        return list;
    }

    private ChatTab tabForKey(String key) {
        try {
            if (key.startsWith("D:")) {
                UUID friend = UUID.fromString(key.substring(2));
                String name = friendUsername(friend);
                if (name == null) {
                    return null;
                }
                return new ChatTab(ChatTab.Kind.FRIEND, name, new ChatTarget(LockTarget.DIRECT, friend, null, name),
                        lockTarget == LockTarget.DIRECT && friend.equals(lockedFriendUuid), unreadDirectCount(friend) > 0);
            }
            if (key.startsWith("G:")) {
                String groupId = key.substring(2);
                for (GroupChats.GroupView group : groupChats.groups()) {
                    if (group.info().partyId().equals(groupId)) {
                        String name = group.info().displayName();
                        return new ChatTab(ChatTab.Kind.GROUP, name, new ChatTarget(LockTarget.GROUP, null, groupId, name),
                                lockTarget == LockTarget.GROUP && groupId.equals(lockedGroupId), group.unread() > 0);
                    }
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    public void useChatTab(ChatTab tab) {
        if (tab.target == null) {
            return;
        }
        if (tab.kind == ChatTab.Kind.GUILD && currentParty == null) {
            tellSelf("You're not in a guild.");
            return;
        }
        lockChatTo(tab.target);
    }

    private void ensureFirstFriendTab() {
        if (settings.firstFriendTabDone) {
            return;
        }
        List<UserRecord> friends = new ArrayList<>(friendsSnapshot());
        if (friends.isEmpty()) {
            return;
        }
        friends.sort((a, b) -> a.username().compareToIgnoreCase(b.username()));
        String key = "D:" + friends.get(0).uuid();
        if (!settings.chatTabs.contains(key)) {
            settings.chatTabs.add(key);
        }
        settings.firstFriendTabDone = true;
        saveSettings();
    }

    public List<TabChoice> configurableTabs() {
        List<TabChoice> list = new ArrayList<>();
        for (GroupChats.GroupView group : groupChats.groups()) {
            String key = "G:" + group.info().partyId();
            list.add(new TabChoice(key, "Group: " + group.info().displayName(), settings.chatTabs.contains(key)));
        }
        List<UserRecord> friends = new ArrayList<>(friendsSnapshot());
        friends.sort((a, b) -> a.username().compareToIgnoreCase(b.username()));
        for (UserRecord friend : friends) {
            String key = "D:" + friend.uuid();
            list.add(new TabChoice(key, friend.username(), settings.chatTabs.contains(key)));
        }
        return list;
    }

    public void setChatTabEnabled(String key, boolean enabled) {
        settings.chatTabs.remove(key);
        if (enabled) {
            settings.chatTabs.add(key);
        }
        saveSettings();
    }

    public boolean isChatTargetActive(ChatTarget target) {
        switch (target.kind) {
            case NONE: return lockTarget == LockTarget.NONE;
            case PARTY: return lockTarget == LockTarget.PARTY;
            case GROUP: return lockTarget == LockTarget.GROUP && target.groupId != null && target.groupId.equals(lockedGroupId);
            case DIRECT: return lockTarget == LockTarget.DIRECT && target.friend != null && target.friend.equals(lockedFriendUuid);
        }
        return false;
    }

    public void lockChatTo(ChatTarget target) {
        switch (target.kind) {
            case NONE:
                unlockChat();
                break;
            case PARTY:
                if (currentParty == null) {
                    tellSelf("\u00a7cYou're not in a guild.");
                    return;
                }
                lockTarget = LockTarget.PARTY;
                lockedFriendUuid = null;
                lockedGroupId = null;
                tellSelf("Chat messages will now be privately sent to your guild.");
                break;
            case GROUP:
                lockTarget = LockTarget.GROUP;
                lockedFriendUuid = null;
                lockedGroupId = target.groupId;
                tellSelf("Chat messages will now be privately sent to " + target.label + ".");
                break;
            case DIRECT:
                lockTarget = LockTarget.DIRECT;
                lockedFriendUuid = target.friend;
                lockedGroupId = null;
                tellSelf("Chat messages will now be privately sent to " + target.label + ".");
                break;
        }
    }

    private final Map<UUID, UserRecord> strangerCache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> strangerPresenceAt = new ConcurrentHashMap<>();

    private List<UserRecord> resolveRecords(List<UUID> uuids) throws Exception {
        UUID me = PlayerIdentity.localUuid();
        long now = System.currentTimeMillis();
        List<UUID> needPresence = new ArrayList<>();
        for (UUID uuid : uuids) {
            if (friendCache.containsKey(uuid) || uuid.equals(me)) {
                continue;
            }
            if (!strangerCache.containsKey(uuid)) {
                UserRecord fetched = backend.getUser(uuid);
                if (fetched != null) {
                    strangerCache.put(uuid, fetched);
                }
            }
            Long at = strangerPresenceAt.get(uuid);
            if (strangerCache.containsKey(uuid) && (at == null || now - at > 30_000L)) {
                needPresence.add(uuid);
            }
        }
        if (!needPresence.isEmpty()) {
            Map<UUID, PresenceInfo> presences = backend.presenceOf(needPresence);
            for (UUID uuid : needPresence) {
                strangerPresenceAt.put(uuid, now);
                PresenceInfo live = presences.get(uuid);
                UserRecord record = strangerCache.get(uuid);
                if (live != null && record != null) {
                    try {
                        strangerCache.put(uuid, record.withLive(live));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }
        List<UserRecord> resolved = new ArrayList<>();
        for (UUID uuid : uuids) {
            UserRecord record = friendCache.get(uuid);
            if (record == null) {
                record = strangerCache.get(uuid);
            }
            if (record == null && uuid.equals(me)) {
                record = backend.getUser(uuid);
            }
            if (record != null && uuid.equals(me)) {
                record = record.withPresence(allowedPresence(Presence.valueOf(LocalKeyStore.get().presence())),
                        backend.signals().serverNowMillis(), null, null);
            }
            resolved.add(record);
        }
        return resolved;
    }

    public void resolveUsersQuietly(List<UUID> uuids, Consumer<List<UserRecord>> onDone, Runnable onFailure) {
        runAsync(() -> {
            List<UserRecord> resolved = resolveRecords(uuids);
            runOnClientThread(() -> onDone.accept(resolved));
        }, e -> runOnClientThread(onFailure));
    }

    public void resolveUsers(List<UUID> uuids, Consumer<List<UserRecord>> onDone) {
        runAsync(() -> {
            List<UserRecord> resolved = resolveRecords(uuids);
            runOnClientThread(() -> onDone.accept(resolved));
        }, e -> reportError("load guild members", e));
    }

    public Presence localPresence() {
        return Presence.valueOf(LocalKeyStore.get().presence());
    }

    private Presence allowedPresence(Presence wanted) {
        if (wanted == Presence.OFFLINE && parental.isLocked(ParentalControls.Control.NO_OFFLINE)) {
            return Presence.ONLINE;
        }
        if (wanted == Presence.DO_NOT_DISTURB && parental.isLocked(ParentalControls.Control.NO_DND)) {
            return Presence.ONLINE;
        }
        return wanted;
    }

    public boolean presenceAllowed(Presence wanted) {
        return allowedPresence(wanted) == wanted;
    }

    public void choosePresence(Presence wanted, Consumer<Presence> onDone) {
        Presence start = localPresence();
        Presence chosen = allowedPresence(wanted);
        if (chosen == start) {
            runOnClientThread(() -> onDone.accept(start));
            return;
        }
        runAsync(() -> {
            backend.setPresence(chosen);
            notifyFriends();
            runOnClientThread(() -> onDone.accept(chosen));
        }, e -> reportError("change your status", e));
    }

    public void cyclePresence(Consumer<Presence> onDone) {
        Presence start = localPresence();
        Presence next = start;
        for (int i = 0; i < 3; i++) {
            switch (next) {
                case ONLINE: next = Presence.DO_NOT_DISTURB; break;
                case DO_NOT_DISTURB: next = Presence.OFFLINE; break;
                case OFFLINE: next = Presence.ONLINE; break;
            }
            if (allowedPresence(next) == next) {
                break;
            }
        }
        Presence chosen = allowedPresence(next);
        if (chosen == start) {
            runOnClientThread(() -> onDone.accept(start));
            return;
        }
        runAsync(() -> {
            backend.setPresence(chosen);
            notifyFriends();
            runOnClientThread(() -> onDone.accept(chosen));
        }, e -> reportError("change your status", e));
    }

    public void sendFriendRequest(String username, Runnable onSuccess, Consumer<String> onError) {
        if (!rateOk("friendRequest", 8, 60_000L)) {
            return;
        }
        runAsync(() -> {
            UserRecord target = backend.lookupUserByUsername(username);
            if (target != null && blockedUuids.contains(target.uuid())) {
                throw new IOException("You've blocked " + username + " - unblock them in Settings first.");
            }
            refreshIncomingRequests();
            refreshOutgoingRequests();
            if (incomingRequests.size() + outgoingRequests.size() >= MAX_PENDING_FRIEND_REQUESTS) {
                throw new IOException("You already have " + MAX_PENDING_FRIEND_REQUESTS + " pending friend requests ("
                        + outgoingRequests.size() + " sent + " + incomingRequests.size() + " received). Accept, decline or cancel some first.");
            }
            String denied = target == null ? null : denialFor(target, target.friendRequestPolicy(), "friend requests");
            if (denied != null) {
                Platform.get().toast("Can't send friend request", denied);
                throw new IOException(denied);
            }
            if (parental.isLocked(ParentalControls.Control.FRIEND_APPROVAL)) {
                UUID other = backend.checkCanRequest(username);
                SocialBackend.Approval approval = backend.getApproval(other);
                if (approval != null && !"send".equals(approval.type())) {
                    backend.deleteApproval(approval.id());
                    approval = null;
                }
                if (approval == null || "pending".equals(approval.status())) {
                    if (approval == null) {
                        backend.requestApproval(other, username, parental.controllingPartyId(), "send");
                        notifyParents();
                    }
                    Platform.get().toast("Waiting for a parent", "A parent has to approve sending " + username + " a friend request.");
                    runOnClientThread(onSuccess);
                    return;
                }
                if (!"approved".equals(approval.status())) {
                    backend.deleteApproval(approval.id());
                    throw new IOException("A parent said no to " + username + ".");
                }
                backend.sendFriendRequest(username);
                backend.deleteApproval(approval.id());
            } else {
                backend.sendFriendRequest(username);
            }
            refreshOutgoingRequests();
            runOnClientThread(() -> {
                notice("Friend request sent", "Sent " + username + " a friend request.");
                onSuccess.run();
            });
        }, e -> runOnClientThread(() -> {
            if (e instanceof BannedException) {
                banned = true;
            }
            String message = describeError(e);
            Platform.get().toast(e instanceof BannedException ? "Banned" : e instanceof SocialBackend.BlockedException ? "Blocked" : "Couldn't send friend request", message);
            onError.accept(message);
        }));
    }

    public void acceptFriendRequest(FriendRequest request, Runnable onDone) {
        runAsync(() -> {
            if (parental.isLocked(ParentalControls.Control.FRIEND_APPROVAL)) {
                SocialBackend.Approval approval = backend.getApproval(request.fromUuid());
                if (approval != null && !"accept".equals(approval.type())) {
                    backend.deleteApproval(approval.id());
                    approval = null;
                }
                if (approval == null) {
                    backend.requestApproval(request.fromUuid(), request.fromUsername(), parental.controllingPartyId(), "accept");
                    notifyParents();
                    Platform.get().toast("Waiting for a parent", "A parent has to approve " + request.fromUsername() + " first.");
                    return;
                }
                if ("pending".equals(approval.status())) {
                    Platform.get().toast("Waiting for a parent", "A parent hasn't answered about " + request.fromUsername() + " yet.");
                    return;
                }
                if (!"approved".equals(approval.status())) {
                    backend.deleteApproval(approval.id());
                    Platform.get().toast("Not approved", "A parent said no to " + request.fromUsername() + ".");
                    backend.declineFriendRequest(request);
                    incomingRequests.remove(request);
                    runOnClientThread(onDone);
                    return;
                }
                backend.acceptFriendRequest(request);
                backend.deleteApproval(approval.id());
                incomingRequests.remove(request);
                refreshFriends(true, true);
                runOnClientThread(onDone);
                return;
            }
            backend.acceptFriendRequest(request);
            incomingRequests.remove(request);
            refreshFriends(true, true);
            runOnClientThread(onDone);
        }, e -> reportError("accept that friend request", e));
    }

    public void declineFriendRequest(FriendRequest request, Runnable onDone) {
        runAsync(() -> {
            backend.declineFriendRequest(request);
            incomingRequests.remove(request);
            runOnClientThread(onDone);
        }, e -> reportError("decline that friend request", e));
    }

    public void cancelFriendRequest(FriendRequest request, Runnable onDone) {
        runAsync(() -> {
            backend.cancelFriendRequest(request);
            outgoingRequests.remove(request);
            pendingOutgoingRequests.remove(request.toUuid());
            runOnClientThread(onDone);
        }, e -> reportError("cancel that friend request", e));
    }

    public void unfriend(UUID friendUuid, Runnable onDone) {
        runAsync(() -> {
            backend.unfriend(friendUuid);
            UserRecord removed = friendCache.remove(friendUuid);
            List<UUID> remaining = cachedFriendUuids;
            if (remaining != null) {
                remaining = new ArrayList<>(remaining);
                remaining.remove(friendUuid);
                cachedFriendUuids = remaining;
            }
            if (removed != null && lastChatMillis(friendUuid) > 0) {
                rememberOtherChat(removed);
            }
            runOnClientThread(onDone);
        }, e -> reportError("remove that friend", e));
    }

    public void sendGameInvite(UUID friendUuid, String friendUsername, Runnable onDone) {
        if (!rateOk("invite", 6, 30_000L)) {
            return;
        }
        String address = hostingJoinable ? hostingAddress : null;
        runAsync(() -> {
            PublicKey friendKey = keyFor(friendUuid);
            UserRecord target = recordFor(friendUuid);
            String denied = target == null ? null : denialFor(target, target.gameInvitePolicy(), "game invites");
            if (denied != null) {
                Platform.get().toast("Can't send invite", denied);
                return;
            }
            backend.sendGameInvite(friendUuid, friendUsername, friendKey, address);
            runOnClientThread(() -> {
                Platform.get().toast("Game invite sent", "Invited " + friendUsername + " to your game.");
                onDone.run();
            });
        }, e -> reportError("send that game invite", e));
    }

    public void toggleDirectLockByUsername(String username) {
        UUID friendUuid = uuidForFriendUsername(username);
        if (friendUuid == null) {
            tellSelf("\u00a7cYou're not friends with '" + username + "' (or they haven't come online yet).");
            return;
        }
        toggleDirectLock(friendUuid, username);
    }

    public void lockToPartyAndSend(String message) {
        if (currentParty == null) {
            tellSelf("\u00a7cYou're not in a guild.");
            return;
        }
        if (lockTarget != LockTarget.PARTY) {
            tellSelf("Chat messages will now be privately sent to your guild.");
        }
        lockTarget = LockTarget.PARTY;
        lockedFriendUuid = null;
        lockedGroupId = null;
        sendPartyMessage(message);
    }

    public void toggleDirectLock(UUID friendUuid, String friendName) {
        if (lockTarget == LockTarget.DIRECT && friendUuid.equals(lockedFriendUuid)) {
            unlockChat();
        } else {
            lockTarget = LockTarget.DIRECT;
            lockedFriendUuid = friendUuid;
            lockedGroupId = null;
            tellSelf("Chat messages will now be privately sent to " + friendName + ".");
        }
    }

    public PartyInfo findGroupByName(String name) {
        for (GroupChats.GroupView group : groupChats.groups()) {
            if (group.info().displayName().equalsIgnoreCase(name.trim())) {
                return group.info();
            }
        }
        return null;
    }

    public void toggleGroupLock(PartyInfo group) {
        if (lockTarget == LockTarget.GROUP && group.partyId().equals(lockedGroupId)) {
            unlockChat();
        } else {
            lockTarget = LockTarget.GROUP;
            lockedFriendUuid = null;
            lockedGroupId = group.partyId();
            tellSelf("Chat messages will now be privately sent to " + group.displayName() + ".");
        }
    }

    public void lockToGroupAndSend(PartyInfo group, String message) {
        if (lockTarget != LockTarget.GROUP || !group.partyId().equals(lockedGroupId)) {
            tellSelf("Chat messages will now be privately sent to " + group.displayName() + ".");
        }
        lockTarget = LockTarget.GROUP;
        lockedFriendUuid = null;
        lockedGroupId = group.partyId();
        sendGroupMessage(group.partyId(), message, null, null);
    }

    public void groupChatCommand(List<String> words) {
        for (int count = words.size(); count >= 1; count--) {
            PartyInfo group = findGroupByName(String.join(" ", words.subList(0, count)));
            if (group != null) {
                String message = String.join(" ", words.subList(count, words.size()));
                if (message.isEmpty()) {
                    toggleGroupLock(group);
                } else {
                    lockToGroupAndSend(group, message);
                }
                return;
            }
        }
        tellSelf("\u00a7cYou're not in a group chat named '" + (words.isEmpty() ? "" : words.get(0)) + "'.");
    }

    public List<String> groupNames() {
        List<String> names = new ArrayList<>();
        for (GroupChats.GroupView group : groupChats.groups()) {
            names.add(group.info().displayName());
        }
        return names;
    }

    public void openHearthChat(String kind, String arg) {
        Platform.get().openHearth(kind, arg);
    }

    public void togglePartyLock() {
        if (currentParty == null) {
            tellSelf("You're not in a guild.");
            return;
        }
        if (lockTarget == LockTarget.PARTY) {
            unlockChat();
        } else {
            lockTarget = LockTarget.PARTY;
            lockedFriendUuid = null;
            lockedGroupId = null;
            tellSelf("Chat messages will now be privately sent to your guild.");
        }
    }

    public void sendDirectByUsername(String username, String message) {
        UUID friendUuid = uuidForFriendUsername(username);
        if (friendUuid == null) {
            for (OtherChat chat : otherChats()) {
                if (chat.name().equalsIgnoreCase(username)) {
                    friendUuid = chat.uuid();
                    break;
                }
            }
        }
        if (friendUuid != null) {
            sendDirect(friendUuid, username, message);
            return;
        }
        runAsync(() -> {
            UserRecord target = backend.lookupUserByUsername(username);
            if (target == null) {
                MojangLookup.Profile profile = backend.mojangProfile(username);
                if (profile == null) {
                    runOnClientThread(() -> tellSelf("\u00a7cNo Minecraft player named '" + username + "'."));
                    return;
                }
                sendDirect(profile.uuid(), profile.name(), message);
                return;
            }
            sendDirect(target.uuid(), target.username(), message);
        }, e -> reportError("send that message", e));
    }

    public void sendDirect(UUID friendUuid, String friendName, String message) {
        sendDirect(friendUuid, friendName, message, null, null);
    }

    public void sendDirect(UUID friendUuid, String friendName, String message, ChatPayload.Reply reply, Path imageFile) {
        sendDirect(friendUuid, friendName, message, reply, imageFile, null);
    }

    public void sendDirect(UUID friendUuid, String friendName, String message, ChatPayload.Reply reply, Path imageFile, java.util.function.Consumer<Boolean> done) {
        if (!rateOk("message", 10, 10_000L)) {
            finished(done, false);
            return;
        }
        String chatId = ChatPayload.newId();
        addPending(friendUuid, new TranscriptLine(true, PlayerIdentity.localUsername(), pendingText(message, imageFile),
                System.currentTimeMillis(), chatId, false, PlayerIdentity.localUuid().toString(),
                reply == null ? null : reply.id(), reply == null ? null : reply.author(), reply == null ? null : reply.text(),
                0L, null, null, 0, 0));
        runAsync(() -> {
            UserRecord target = recordFor(friendUuid);
            if (target == null || target.publicKeyBase64() == null) {
                outbox.add(new Outbox.Entry(friendUuid.toString(), friendName, message, chatId, System.currentTimeMillis()));
                transcriptStore.appendDirect(friendUuid, new TranscriptLine(true, PlayerIdentity.localUsername(), message,
                        System.currentTimeMillis(), chatId, false, PlayerIdentity.localUuid().toString(),
                        reply == null ? null : reply.id(), reply == null ? null : reply.author(), reply == null ? null : reply.text(),
                        0L, null, null, 0, 0));
                removePending(friendUuid, chatId);
                runOnClientThread(() -> showInChat(directLine(false, friendUuid, friendName, filtered(message), null)));
                finished(done, false);
                return;
            }
            String denied = denialFor(target, target.messagePolicy(), "messages");
            PublicKey publicKey = denied == null ? keyFor(friendUuid) : null;
            if (denied == null && publicKey == null) {
                denied = "Don't have " + friendName + "'s public key yet - try again in a moment.";
            }
            if (denied != null) {
                String reason = denied;
                removePending(friendUuid, chatId);
                runOnClientThread(() -> {
                    tellSelf("\u00a7c" + reason);
                    Platform.get().toast("Can't send message", reason);
                });
                finished(done, false);
                return;
            }
            ImageService.Prepared picture = imageFile == null ? null : ImageService.prepare(imageFile);
            ChatPayload.Image image = picture == null ? null
                    : new ChatPayload.Image(picture.id(), picture.width(), picture.height(), null);
            if (picture != null) {
                List<String> pieces = picture.chunks();
                for (int i = 0; i < pieces.size(); i++) {
                    backend.sendDirectMessage(friendUuid, publicKey,
                            ChatPayload.chunk(ChatPayload.newId(), picture.id(), i, pieces.size(), pieces.get(i)));
                }
            }
            backend.sendDirectMessage(friendUuid, publicKey, ChatPayload.message(chatId, message, reply, image));
            if (!isFriend(friendUuid)) {
                rememberOtherChat(target);
            }
            reopenChat(friendUuid);
            transcriptStore.appendDirect(friendUuid, new TranscriptLine(true, PlayerIdentity.localUsername(), message,
                    System.currentTimeMillis(), chatId, false, PlayerIdentity.localUuid().toString(),
                    reply == null ? null : reply.id(), reply == null ? null : reply.author(), reply == null ? null : reply.text(),
                    0L, null, picture == null ? null : picture.id(), picture == null ? 0 : picture.width(), picture == null ? 0 : picture.height()));
            removePending(friendUuid, chatId);
            finished(done, true);
            runOnClientThread(() -> showInChat(directLine(false, friendUuid, friendName, picture != null && Compat.isBlank(message) ? "(screenshot)" : filtered(message), null)));
        }, e -> {
            finished(done, false);
            removePending(friendUuid, chatId);
            reportError("send that message", e);
        });
    }

    private void sendControl(UUID target, String payload) {
        runAsync(() -> {
            PublicKey key = keyFor(target);
            if (key != null) {
                backend.sendDirectMessage(target, key, payload);
            }
        }, e -> {   });
    }

    public void editDirectMessage(UUID friendUuid, String chatId, String newText) {
        String text = newText.trim();
        if (text.isEmpty() || chatId == null) {
            return;
        }
        boolean changed = transcriptStore.editDirectLine(friendUuid, chatId, line -> !line.outgoing() ? line : line.withText(text, true));
        if (changed) {
            sendControl(friendUuid, ChatPayload.edit(ChatPayload.newId(), chatId, text));
        }
    }

    public void deleteDirectMessage(UUID friendUuid, String chatId) {
        if (chatId != null && transcriptStore.removeDirectLine(friendUuid, chatId, true)) {
            sendControl(friendUuid, ChatPayload.delete(ChatPayload.newId(), chatId));
        }
    }

    public void editPartyMessage(String chatId, String newText) {
        PartyInfo party = currentParty;
        String text = newText.trim();
        if (party == null || chatId == null || text.isEmpty()) {
            return;
        }
        sendPartyPayload(party, ChatPayload.edit(ChatPayload.newId(), chatId, text));
    }

    public void deletePartyMessage(String chatId) {
        PartyInfo party = currentParty;
        if (party == null || chatId == null) {
            return;
        }
        sendPartyPayload(party, ChatPayload.delete(ChatPayload.newId(), chatId));
    }

    private void sendPartyPayload(PartyInfo party, String payload) {
        runAsync(() -> {
            String firebaseId = backend.sendPartyMessage(party.partyId(), payload);
            seenPartyMessageIds.add(firebaseId);
            addToPartyLog(party.partyId(), firebaseId, PlayerIdentity.localUuid(), payload, System.currentTimeMillis());
            notifyPartyChat(party);
        }, e -> reportError("change that guild message", e));
    }

    public void setDirectPinned(UUID friendUuid, String lineId, boolean on) {
        if (lineId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        String me = PlayerIdentity.localUsername();
        if (transcriptStore.editDirectLine(friendUuid, lineId, line -> line.withPin(on ? now : 0L, on ? me : null))) {
            sendControl(friendUuid, ChatPayload.pin(ChatPayload.newId(), lineId, on));
        }
    }

    public void setPartyPinned(String lineId, boolean on) {
        PartyInfo party = currentParty;
        if (party != null && lineId != null) {
            sendPartyPayload(party, ChatPayload.pin(ChatPayload.newId(), lineId, on));
        }
    }

    public void promoteToLeader(UUID member, Runnable onDone) {
        PartyInfo party = currentParty;
        if (party == null || !PlayerIdentity.localUuid().equals(party.leaderUuid())) {
            notice("Can't do that", "Only the guild leader can do that.");
            return;
        }
        runAsync(() -> {
            backend.transferLeadership(party.partyId(), member);
            PartyInfo updated = backend.getParty(party.partyId());
            if (updated != null) {
                currentParty = updated;
                notifyPartyMembers(updated);
            }
            runOnClientThread(() -> {
                notice("New guild leader", nameOf(member) + " is the guild leader now.");
                onDone.run();
            });
        }, e -> reportError("make them the guild leader", e));
    }

    public void purgeEverything(Runnable onDone) {
        if (parental.isLocked(ParentalControls.Control.NO_PURGE)) {
            notice("Can't purge", "Parental controls don't allow you to purge.");
            return;
        }
        runAsync(() -> {
            List<UUID> contacts = new ArrayList<>(friendCache.keySet());
            for (OtherChat chat : otherChats()) {
                if (!contacts.contains(chat.uuid())) {
                    contacts.add(chat.uuid());
                }
            }
            for (UUID contact : contacts) {
                try {
                    PublicKey key = keyFor(contact);
                    if (key != null) {
                        backend.sendDirectMessage(contact, key, ChatPayload.purge(ChatPayload.newId()));
                    }
                } catch (Exception ignored) {
                }
            }
            for (UUID friend : new ArrayList<>(friendCache.keySet())) {
                try {
                    backend.unfriend(friend);
                } catch (Exception ignored) {
                }
            }
            PartyInfo party = currentParty;
            if (party != null) {
                try {
                    backend.deleteMyPartyMessages(party.partyId());
                    backend.leaveParty(party.partyId());
                    notifyPartyMembers(party);
                } catch (Exception ignored) {
                }
                forgetParty(party.partyId());
                currentParty = null;
            }
            lockTarget = LockTarget.NONE;
            backend.deleteRequestsAndInvites();

            friendCache.clear();
            cachedFriendUuids = new ArrayList<>();
            synchronized (otherChats) {
                otherChats.clear();
            }
            otherChatRecords.clear();
            incomingRequests.clear();
            outgoingRequests.clear();
            incomingPartyInvites.clear();
            pendingOutgoingRequests.clear();
            synchronized (pendingDirect) {
                pendingDirect.clear();
            }
            consumedDirectIds.clear();
            notifiedDirectIds.clear();
            notifiedFriendRequestIds.clear();
            notifiedPartyInviteIds.clear();
            seenIncomingRequestIds.clear();
            seenPartyInviteIds.clear();
            viewedFriendRequestIds.clear();
            viewedPartyInviteIds.clear();
            seenByThem.clear();
            closedChats.clear();
            unreadDividers.clear();
            pendingPinAt.clear();
            pendingPinBy.clear();
            lastDirectMessageSender = null;
            transcriptStore.clearAll();
            ChatImageStore.clearAll();
            persistBadges();
            runOnClientThread(() -> {
                notice("Purge finished", "Everyone was unfriended, your messages were removed, and you left your guild.");
                onDone.run();
            });
        }, e -> reportError("purge everything", e));
    }

    public String seenUpToId(UUID friendUuid) {
        return seenByThem.get(friendUuid);
    }

    public long unreadDividerMillis(UUID friendUuid) {
        Long millis = unreadDividers.get(friendUuid);
        return millis == null ? 0L : millis;
    }

    public long partyUnreadDividerMillis() {
        return partyUnreadDividerMillis;
    }

    public void closeChat(UUID uuid) {
        if (isFriend(uuid)) {
            closedChats.put(uuid, System.currentTimeMillis());
            persistBadges();
        } else {
            removeOtherChat(uuid);
        }
    }

    public void reopenChat(UUID uuid) {
        if (closedChats.remove(uuid) != null) {
            persistBadges();
        }
    }

    private void refreshOtherChatRecords(boolean refreshDocs) {
        List<OtherChat> chats = otherChats();
        int limit = Math.min(chats.size(), 25);
        List<UUID> people = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            if (!isFriend(chats.get(i).uuid())) {
                people.add(chats.get(i).uuid());
            }
        }
        Map<UUID, PresenceInfo> presences = people.isEmpty() || !refreshDocs ? Compat.mapOf() : backend.presenceOf(people);
        for (UUID uuid : people) {
            try {
                UserRecord record = otherChatRecords.get(uuid);
                if (record == null || refreshDocs) {
                    record = backend.getUser(uuid);
                }
                PresenceInfo live = presences.get(uuid);
                if (record != null && live != null) {
                    try {
                        record = record.withLive(live);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                if (record != null) {
                    otherChatRecords.put(uuid, record);
                }
            } catch (Exception ignored) {
            }
        }
    }

    public void replyToLastSender(String message) {
        UUID target = lastDirectMessageSender;
        if (target == null) {
            tellSelf("\u00a7cNobody has messaged you yet this session.");
            return;
        }
        sendDirect(target, friendUsername(target), message);
    }

    public boolean interceptOutgoingChatIfLocked(String plainChatMessage) {
        if (lockTarget == LockTarget.DIRECT && lockedFriendUuid != null) {
            sendDirect(lockedFriendUuid, friendUsername(lockedFriendUuid), plainChatMessage);
            return true;
        } else if (lockTarget == LockTarget.PARTY) {
            sendPartyMessage(plainChatMessage);
            return true;
        } else if (lockTarget == LockTarget.GROUP && lockedGroupId != null) {
            if (groupChats.info(lockedGroupId) == null) {
                tellSelf("\u00a7cThat group chat is gone, so your message was not sent.");
                unlockChat();
                return true;
            }
            sendGroupMessage(lockedGroupId, plainChatMessage, null, null);
            return true;
        }
        return false;
    }

    private UUID uuidForFriendUsername(String username) {
        for (UserRecord record : friendCache.values()) {
            if (record.username().equalsIgnoreCase(username)) {
                return record.uuid();
            }
        }
        return null;
    }

    public void createParty(Runnable onDone) {
        runAsync(() -> {
            String partyId = backend.createParty();
            currentParty = backend.getParty(partyId);
            lastParentalRefreshMillis = 0L;
            initPartyCursors(partyId, true);
            runOnClientThread(onDone);
        }, e -> reportError("create a guild", e));
    }

    public void inviteFriendToParty(UUID friendUuid, Runnable onDone) {
        if (!rateOk("invite", 6, 30_000L)) {
            return;
        }
        PartyInfo party = currentParty;
        if (party == null) {
            return;
        }
        if (!party.canInvite(PlayerIdentity.localUuid())) {
            notice("Can't invite", "You can't send invites in this guild right now - check who is allowed to invite in Guild Settings.");
            return;
        }
        if (party.members().contains(friendUuid)) {
            notice("Can't invite", "That player is already in your guild.");
            return;
        }
        runAsync(() -> {
            UserRecord target = recordFor(friendUuid);
            String denied = target == null ? null : denialFor(target, target.partyInvitePolicy(), "guild invites");
            if (denied != null) {
                Platform.get().toast("Can't send invite", denied);
                return;
            }
            PublicKey publicKey = keyFor(friendUuid);
            if (publicKey == null) {
                notice("Can't invite yet", "Don't have that player's public key yet - try again in a moment.");
                return;
            }
            backend.inviteToParty(party, friendUuid, publicKey);
            String inviteeName = nameOf(friendUuid);
            runOnClientThread(() -> {
                notice("Guild invite sent", "Invited " + inviteeName + " to your guild.");
                onDone.run();
            });
        }, e -> reportError("send that guild invite", e));
    }

    public void acceptPartyInvite(PartyInvite invite, Runnable onDone) {
        if (!invite.isGroup() && currentParty != null) {
            String text = "You can't be in two guilds at once - leave your current guild first.";
            Platform.get().toast("Can't join", text);
            return;
        }
        runAsync(() -> {
            acceptPartyInviteInternal(invite);
            incomingPartyInvites.remove(invite);
            runOnClientThread(onDone);
        }, e -> reportError("accept that guild invite", e));
    }

    private void acceptPartyInviteInternal(PartyInvite invite) throws Exception {
        PublicKey inviterPublicKey = publicKeyCache.get(invite.fromUuid());
        if (inviterPublicKey == null) {
            UserRecord fetched = backend.getUser(invite.fromUuid());
            if (fetched == null || fetched.publicKeyBase64() == null) {
                return;
            }
            inviterPublicKey = CryptoBox.decodePublicKey(fetched.publicKeyBase64());
        }
        backend.acceptPartyInvite(invite, inviterPublicKey);
        PartyInfo party = backend.getParty(invite.partyId());
        if (invite.isGroup()) {
            groupChats.joined(party);
            notifyPartyMembers(party);
            return;
        }
        currentParty = party;
        lastParentalRefreshMillis = 0L;
        initPartyCursors(invite.partyId(), false);
        notifyPartyMembers(party);
    }

    public void declinePartyInvite(PartyInvite invite, Runnable onDone) {
        runAsync(() -> {
            backend.declinePartyInvite(invite);
            incomingPartyInvites.remove(invite);
            runOnClientThread(onDone);
        }, e -> reportError("decline that guild invite", e));
    }

    public void kickFromParty(UUID targetUuid, Runnable onDone) {
        PartyInfo party = currentParty;
        UUID me = PlayerIdentity.localUuid();
        if (party == null || !party.canModerate(me)
                || (!me.equals(party.leaderUuid()) && !party.isOrdinaryMember(targetUuid))) {
            notice("Can't do that", "You can't remove that player.");
            return;
        }
        runAsync(() -> {
            backend.kickFromParty(party.partyId(), targetUuid);
            currentParty = backend.getParty(party.partyId());
            notifyPartyMembers(party);
            backend.signals().bump(targetUuid, "party");
            runOnClientThread(onDone);
        }, e -> reportError("kick that player", e));
    }

    public void setParentPermission(UUID member, boolean allowed, Runnable onDone) {
        PartyInfo party = currentParty;
        if (party == null || !PlayerIdentity.localUuid().equals(party.leaderUuid())) {
            notice("Can't do that", "Only the guild leader can do that.");
            return;
        }
        runAsync(() -> {
            backend.setParentPermission(party.partyId(), member, allowed);
            PartyInfo updated = backend.getParty(party.partyId());
            if (updated != null) {
                currentParty = updated;
                notifyPartyMembers(updated);
                backend.signals().bump(member, "parental");
            }
            runOnClientThread(() -> {
                notice("Parent permissions", nameOf(member) + (allowed ? " can set parental controls." : " can no longer set parental controls."));
                onDone.run();
            });
        }, e -> reportError("change that admin's parent permissions", e));
    }

    private void notifyParents() {
        PartyInfo party = currentParty;
        String controlling = parental.controllingPartyId();
        if (party == null || controlling == null || !controlling.equals(party.partyId())) {
            return;
        }
        for (UUID member : party.members()) {
            if (party.canParent(member)) {
                backend.signals().bump(member, "parental");
            }
        }
    }

    private void announcePendingApprovals() {
        PartyInfo party = controllingParty();
        if (party == null) {
            return;
        }
        try {
            for (SocialBackend.Approval approval : backend.pendingApprovals(party.partyId())) {
                if (announcedApprovals.add(approval.id() + approval.type())) {
                    notifyEvent(UserSettings.NotificationType.PARENT_APPROVAL, approval.child(), "Approval needed",
                            approval.childName() + ("send".equals(approval.type()) ? " wants to add " : " wants to accept ") + approval.otherName());
                }
            }
        } catch (IOException | InterruptedException ignored) {
        }
    }

    private final java.util.Set<String> announcedApprovals = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public void setPartyAdmin(UUID member, boolean admin, Runnable onDone) {
        PartyInfo party = currentParty;
        if (party == null || !PlayerIdentity.localUuid().equals(party.leaderUuid())) {
            notice("Can't do that", "Only the guild leader can do that.");
            return;
        }
        runAsync(() -> {
            if (admin) {
                backend.promoteToAdmin(party.partyId(), member);
            } else {
                backend.demoteAdmin(party.partyId(), member);
            }
            PartyInfo updated = backend.getParty(party.partyId());
            if (updated != null) {
                currentParty = updated;
                notifyPartyMembers(updated);
            }
            runOnClientThread(() -> {
                notice("Guild admins", nameOf(member) + (admin ? " is an admin now." : " is no longer an admin."));
                onDone.run();
            });
        }, e -> reportError("change that player's role", e));
    }

    public void updateInviteMode(InviteMode inviteMode, Runnable onDone) {
        PartyInfo party = currentParty;
        if (party == null || !PlayerIdentity.localUuid().equals(party.leaderUuid())) {
            return;
        }
        runAsync(() -> {
            backend.updateInviteMode(party.partyId(), inviteMode);
            currentParty = backend.getParty(party.partyId());
            notifyPartyMembers(party);
            runOnClientThread(onDone);
        }, e -> reportError("update guild settings", e));
    }

    public void leaveParty(Runnable onDone) {
        PartyInfo party = currentParty;
        if (party == null) {
            return;
        }
        String controlling = parental.controllingPartyId();
        boolean controlled = controlling != null && controlling.equals(party.partyId()) && !party.canModerate(PlayerIdentity.localUuid());
        runAsync(() -> {
            backend.leaveParty(party.partyId());
            if (controlled) {
                try {
                    backend.markControlsLeft();
                } catch (IOException ignored) {
                }
            }
            notifyPartyMembers(party);
            forgetParty(party.partyId());
            currentParty = null;
            lastParentalRefreshMillis = 0L;
            if (lockTarget == LockTarget.PARTY) {
                unlockChat();
            }
            runOnClientThread(onDone);
        }, e -> reportError("leave the guild", e));
    }

    public void sendPartyMessage(String message) {
        sendPartyMessage(message, null, null);
    }

    public void sendPartyMessage(String message, ChatPayload.Reply reply, Path imageFile) {
        sendPartyMessage(message, reply, imageFile, null);
    }

    public void sendPartyMessage(String message, ChatPayload.Reply reply, Path imageFile, java.util.function.Consumer<Boolean> done) {
        if (!rateOk("message", 10, 10_000L)) {
            finished(done, false);
            return;
        }
        PartyInfo party = currentParty;
        if (party == null) {
            tellSelf("\u00a7cYou're not in a guild.");
            finished(done, false);
            return;
        }
        String chatId = ChatPayload.newId();
        addPending(null, new TranscriptLine(true, PlayerIdentity.localUsername(), pendingText(message, imageFile),
                System.currentTimeMillis(), chatId, false, PlayerIdentity.localUuid().toString(),
                reply == null ? null : reply.id(), reply == null ? null : reply.author(), reply == null ? null : reply.text(),
                0L, null, null, 0, 0));
        runAsync(() -> {
            ImageService.Prepared picture = imageFile == null ? null : ImageService.prepare(imageFile);
            ChatPayload.Image image = picture == null ? null
                    : new ChatPayload.Image(picture.id(), picture.width(), picture.height(), null);
            if (picture != null) {
                List<String> pieces = picture.chunks();
                for (int i = 0; i < pieces.size(); i++) {
                    seenPartyMessageIds.add(backend.sendPartyMessage(party.partyId(),
                            ChatPayload.chunk(ChatPayload.newId(), picture.id(), i, pieces.size(), pieces.get(i))));
                }
            }
            String payload = ChatPayload.message(chatId, message, reply, image);
            String messageId = backend.sendPartyMessage(party.partyId(), payload);
            seenPartyMessageIds.add(messageId);
            addToPartyLog(party.partyId(), messageId, PlayerIdentity.localUuid(), payload, System.currentTimeMillis());
            removePending(null, chatId);
            finished(done, true);
            runOnClientThread(() -> showInChat(guildLine(PlayerIdentity.localUsername(), picture != null && Compat.isBlank(message) ? "(screenshot)" : filtered(message))));
            notifyPartyChat(party);
        }, e -> {
            finished(done, false);
            removePending(null, chatId);
            reportError("send that guild message", e);
        });
    }

    private void applyPresenceOptions() {
        backend.setPresenceOptions(!settings.showLastOnline, singlePlayer ? "single" : "");
    }

    public void setSinglePlayer(boolean single) {
        if (single == singlePlayer) {
            return;
        }
        singlePlayer = single;
        publishHostingState();
    }

    public void setShowLastOnline(boolean show) {
        settings.showLastOnline = show;
        saveSettings();
        applyPresenceOptions();
        Presence now = localPresence();
        runAsync(() -> {
            backend.publishPresenceWithoutSaving(allowedPresence(now));
            notifyFriends();
        }, e -> {   });
    }

    public static final class PresenceNote {
        private final String text;
        private final boolean playing;

        PresenceNote(String text, boolean playing) {
            this.text = text;
            this.playing = playing;
        }

        public String text() { return text; }

        public boolean playing() { return playing; }
    }

    public PresenceNote presenceNote(UserRecord who) {
        long now = serverNowMillis();
        Presence effective = who.effectivePresence(now, PRESENCE_STALE_AFTER_MILLIS);
        if (effective == Presence.OFFLINE) {
            if (who.hideLastSeen()) {
                return null;
            }
            long since = who.presence() == Presence.OFFLINE && who.offlineSinceMillis() > 0 ? who.offlineSinceMillis() : who.lastSeenMillis();
            if (since <= 0) {
                return null;
            }
            return new PresenceNote("Last online " + caldoris.hearth.util.AgoFormat.ago(now - since), false);
        }
        if ("single".equals(who.playingWhere())) {
            return new PresenceNote("Playing in a single-player world", true);
        }
        String address = who.joinAddress();
        if (who.joinable() && address != null && !address.trim().isEmpty()) {
            return new PresenceNote("Playing on " + address.trim(), true);
        }
        return null;
    }

    public void setHosting(boolean joinable, String address) {
        myJoinable = joinable;
        hostingJoinable = joinable;
        hostingAddress = address;
        publishHostingState();
    }

    public boolean amIJoinable() {
        return myJoinable;
    }

    public static final class ParentalPerson {
        private final UUID uuid;
        private final String name;
        private final boolean owner;

        public ParentalPerson(UUID uuid, String name, boolean owner) {
            this.uuid = uuid;
            this.name = name;
            this.owner = owner;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }

        public boolean owner() { return owner; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ParentalPerson)) return false;
            ParentalPerson that = (ParentalPerson) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name) && owner == that.owner;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name, owner });
        }

        @Override
        public String toString() {
            return "ParentalPerson[" + "uuid=" + uuid + ", " + "name=" + name + ", " + "owner=" + owner + "]";
        }
    }

    public String parentalLock(ParentalControls.Control control) {
        return parental.lockValue(control);
    }

    private void refreshParentalIfDue() {
        long now = System.currentTimeMillis();
        if (now - lastParentalRefreshMillis < 1_800_000) {
            return;
        }
        lastParentalRefreshMillis = now;
        try {
            UUID me = PlayerIdentity.localUuid();
            PartyInfo party = currentParty;
            Set<String> controllerParties = new HashSet<>();
            if (party != null && !party.isGroup() && party.canModerate(me)) {
                controllerParties.add(party.partyId());
            }
            announcePendingApprovals();
            Map<String, String> locks = Compat.mapOf();
            if (controllerParties.isEmpty()) {
                locks = backend.getParentalLocks(me);
                String setBy = locks.get(SocialBackend.PARTY_KEY);
                if (setBy != null) {
                    PartyInfo origin = backend.getParty(setBy);
                    boolean member = origin != null && origin.members().contains(me);
                    if (origin == null) {
                        backend.removeOwnControlsIfAllowed();
                        locks = Compat.mapOf();
                    } else if (!member) {
                        String leftAt = locks.get(SocialBackend.LEFT_AT_KEY);
                        if (leftAt == null) {
                            try {
                                backend.markControlsLeft();
                            } catch (IOException ignored) {
                            }
                        } else if (System.currentTimeMillis() > Long.parseLong(leftAt) + SocialBackend.PARTY_COOLDOWN_MILLIS
                                && backend.removeOwnControlsIfAllowed()) {
                            locks = Compat.mapOf();
                        }
                    }
                }
            }
            parental.update(me, controllerParties, locks);
            if (controllerParties.isEmpty()) {
                parental.refreshOthers(backend);
            }
            Platform.get().applyHiding();
            if (parental.applyTo(settings)) {
                saveSettings();
                applyPresenceOptions();
                publishHostingState();
                notice("Parental controls", "Parental controls changed some of your settings.");
            }
            Presence current = localPresence();
            if (allowedPresence(current) != current) {
                backend.setPresence(allowedPresence(current));
            }
            if (parental.isLocked(ParentalControls.Control.FRIEND_APPROVAL)) {
                handleApprovalAnswers();
            }
        } catch (Exception e) {
        }
    }

    private void handleApprovalAnswers() throws Exception {
        List<SocialBackend.Approval> answered = backend.myAnsweredApprovals();
        if (answered.isEmpty()) {
            return;
        }
        refreshIncomingRequests();
        for (SocialBackend.Approval approval : answered) {
            boolean approved = "approved".equals(approval.status());
            if ("send".equals(approval.type())) {
                if (approved) {
                    try {
                        backend.sendFriendRequest(approval.otherName());
                        refreshOutgoingRequests();
                        Platform.get().toast("Approved", "Your friend request to " + approval.otherName() + " was sent.");
                    } catch (IOException e) {
                        Platform.get().toast("Couldn't send friend request", describeError(e));
                    }
                } else {
                    Platform.get().toast("Not approved", "A parent said no to " + approval.otherName() + ".");
                }
                backend.deleteApproval(approval.id());
                continue;
            }
            FriendRequest match = null;
            for (FriendRequest request : incomingRequests) {
                if (request.fromUuid().equals(approval.other())) {
                    match = request;
                }
            }
            if (match != null && approved) {
                backend.acceptFriendRequest(match);
                incomingRequests.remove(match);
                refreshFriends(true, true);
                Platform.get().toast("Approved", "You and " + approval.otherName() + " are now friends.");
            } else if (match != null) {
                backend.declineFriendRequest(match);
                incomingRequests.remove(match);
                Platform.get().toast("Not approved", "A parent said no to " + approval.otherName() + ".");
            }
            backend.deleteApproval(approval.id());
        }
    }

    public boolean isParent() {
        return controllingParty() != null;
    }

    private PartyInfo controllingParty() {
        PartyInfo party = currentParty;
        return party != null && !party.isGroup() && party.canParent(PlayerIdentity.localUuid()) ? party : null;
    }

    public void parentalPendingApprovals(Consumer<List<SocialBackend.Approval>> onDone) {
        PartyInfo party = controllingParty();
        if (party == null) {
            onDone.accept(Compat.listOf());
            return;
        }
        runAsync(() -> {
            List<SocialBackend.Approval> list = backend.pendingApprovals(party.partyId());
            runOnClientThread(() -> onDone.accept(list));
        }, e -> reportError("load the friend requests waiting for approval", e));
    }

    public void parentalAnswer(SocialBackend.Approval approval, boolean approved, Runnable onDone, Consumer<String> onError) {
        runAsync(() -> {
            if (controllingParty() == null) {
                throw new IOException("Only a guild's leader or admins can do that.");
            }
            backend.answerApproval(approval.id(), approved);
            backend.signals().bump(approval.child(), "parental");
            runOnClientThread(onDone);
        }, e -> runOnClientThread(() -> onError.accept(describeError(e))));
    }

    public boolean isControlledByMyParty() {
        PartyInfo party = currentParty;
        String controlling = parental.controllingPartyId();
        return party != null && controlling != null && controlling.equals(party.partyId()) && !party.canModerate(PlayerIdentity.localUuid());
    }

    public boolean parentalBlocks(ParentalControls.Control control) {
        return parental.isLocked(control);
    }

    public void parentalLoadTarget(String name, java.util.function.BiConsumer<UUID, Map<String, String>> onDone, Consumer<String> onError) {
        runAsync(() -> {
            PartyInfo party = controllingParty();
            if (party == null) {
                throw new IOException("Only a guild's leader or admins can set parental controls.");
            }
            UUID target = backend.lookupUuidByUsername(name.trim());
            if (target == null) {
                throw new IOException(name.trim() + " isn't in your guild.");
            }
            Map<String, String> locks = backend.getParentalLocks(target);
            boolean leftButControlled = !party.members().contains(target) && party.partyId().equals(locks.get(SocialBackend.PARTY_KEY));
            if (!party.members().contains(target) && !leftButControlled) {
                throw new IOException(name.trim() + " isn't in your guild.");
            }
            if (party.members().contains(target) && !party.isOrdinaryMember(target)) {
                throw new IOException(name.trim() + " is the leader or an admin of your guild, so controls can't be put on them.");
            }
            runOnClientThread(() -> onDone.accept(target, locks));
        }, e -> runOnClientThread(() -> onError.accept(describeError(e))));
    }

    public void parentalApply(UUID target, Map<String, String> locks, Runnable onDone, Consumer<String> onError) {
        runAsync(() -> {
            PartyInfo party = backend.getParty(controllingParty() == null ? "" : controllingParty().partyId());
            boolean left = party != null && !party.members().contains(target) && locks.isEmpty();
            if (party == null || (!party.isOrdinaryMember(target) && !left)) {
                throw new IOException("They have to be an ordinary member of your guild.");
            }
            backend.setParentalLocks(target, locks, party.partyId());
            backend.signals().bump(target, "parental");
            runOnClientThread(onDone);
        }, e -> runOnClientThread(() -> onError.accept(describeError(e))));
    }

    public void parentalControlledList(Consumer<List<ParentalPerson>> onDone) {
        PartyInfo party = controllingParty();
        if (party == null) {
            onDone.accept(Compat.listOf());
            return;
        }
        runAsync(() -> {
            List<ParentalPerson> people = new ArrayList<>();
            for (UUID uuid : backend.listControlledInParty(party.partyId())) {
                people.add(new ParentalPerson(uuid, nameOf(uuid), false));
            }
            runOnClientThread(() -> onDone.accept(people));
        }, e -> reportError("load the list of players with parental controls", e));
    }

    private void refreshBlocks() throws Exception {
        List<BlockedPlayer> latest = backend.listBlocked();
        blockedList.clear();
        blockedList.addAll(latest);
        blockedUuids.clear();
        for (BlockedPlayer blocked : latest) {
            blockedUuids.add(blocked.uuid());
        }
    }

    public boolean isBlocked(UUID uuid) {
        return uuid != null && blockedUuids.contains(uuid);
    }

    public List<BlockedPlayer> blockedSnapshot() {
        return new ArrayList<>(blockedList);
    }

    public void blockPlayer(UUID uuid, String name, Runnable onDone) {
        runAsync(() -> {
            backend.blockPlayer(uuid, name);
            blockedUuids.add(uuid);
            blockedList.removeIf(b -> b.uuid().equals(uuid));
            blockedList.add(new BlockedPlayer(uuid, name));
            friendCache.remove(uuid);
            List<UUID> remaining = cachedFriendUuids;
            if (remaining != null) {
                remaining = new ArrayList<>(remaining);
                remaining.remove(uuid);
                cachedFriendUuids = remaining;
            }
            incomingRequests.removeIf(request -> request.fromUuid().equals(uuid));
            outgoingRequests.removeIf(request -> request.toUuid().equals(uuid));
            incomingPartyInvites.removeIf(invite -> invite.fromUuid().equals(uuid));
            closeChat(uuid);
            backend.signals().bump(uuid, "friends");
            runOnClientThread(() -> {
                notice("Blocked", "Blocked " + name + ".");
                onDone.run();
            });
        }, e -> reportError("block that player", e));
    }

    public void unblockPlayer(UUID uuid, Runnable onDone) {
        runAsync(() -> {
            backend.unblockPlayer(uuid);
            blockedUuids.remove(uuid);
            blockedList.removeIf(b -> b.uuid().equals(uuid));
            runOnClientThread(onDone);
        }, e -> reportError("unblock that player", e));
    }

    public void reportPlayer(UUID uuid, String name, String reason, boolean includeChat, Runnable onDone, Consumer<String> onError) {
        if (!rateOk("report", 3, 60_000L)) {
            return;
        }
        runAsync(() -> {
            StringBuilder context = new StringBuilder();
            if (includeChat) {
                java.text.SimpleDateFormat time = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm");
                List<TranscriptLine> direct = new ArrayList<>(directTranscript(uuid));
                appendReportLines(context, "Direct chat", direct, time, null);
                appendReportLines(context, "Guild chat (their lines)", partyTranscript(), time, uuid.toString());
                for (GroupChats.GroupView group : groupChats.groups()) {
                    if (group.info().members().contains(uuid)) {
                        appendReportLines(context, "Group chat \"" + group.info().displayName() + "\" (their lines)",
                                groupChats.transcript(group.info().partyId()), time, uuid.toString());
                    }
                }
            }
            backend.submitReport(uuid, name, reason, context.toString());
            runOnClientThread(() -> {
                notice("Report sent", "Thanks - your report about " + name + " was sent.");
                onDone.run();
            });
        }, e -> runOnClientThread(() -> onError.accept(describeError(e))));
    }

    private static void appendReportLines(StringBuilder out, String title, List<TranscriptLine> lines,
                                          java.text.SimpleDateFormat time, String onlyAuthorUuid) {
        List<TranscriptLine> chosen = new ArrayList<>();
        for (TranscriptLine line : lines) {
            if (onlyAuthorUuid == null || onlyAuthorUuid.equals(line.authorUuid())) {
                chosen.add(line);
            }
        }
        if (chosen.isEmpty()) {
            return;
        }
        out.append("== ").append(title).append(" ==\n");
        for (TranscriptLine line : chosen.subList(Math.max(0, chosen.size() - 15), chosen.size())) {
            String text = line.text() == null ? "" : line.text().replace('\n', ' ');
            if (text.length() > 300) {
                text = text.substring(0, 300) + "...";
            }
            out.append('[').append(time.format(new java.util.Date(line.atMillis()))).append("] ")
                    .append(line.authorName()).append(": ").append(text).append('\n');
        }
    }

    public void createGroup(String name, Consumer<String> onCreated) {
        runAsync(() -> {
            String id = groupChats.createNow(name);
            runOnClientThread(() -> onCreated.accept(id));
        }, e -> reportError("create a group chat", e));
    }

    public void sendGroupMessage(String groupId, String text, ChatPayload.Reply reply, Path imageFile) {
        sendGroupMessage(groupId, text, reply, imageFile, null);
    }

    public void sendGroupMessage(String groupId, String text, ChatPayload.Reply reply, Path imageFile, java.util.function.Consumer<Boolean> done) {
        if (!rateOk("message", 10, 10_000L)) {
            finished(done, false);
            return;
        }
        if ((text == null || Compat.isBlank(text)) && imageFile == null) {
            finished(done, false);
            return;
        }
        runAsync(() -> {
            groupChats.sendNow(groupId, text == null ? "" : text, reply, imageFile);
            finished(done, true);
            PartyInfo info = groupChats.info(groupId);
            if (info != null) {
                String echo = text == null || Compat.isBlank(text) ? "(screenshot)" : filtered(text);
                runOnClientThread(() -> showInChat(groupLine(info, PlayerIdentity.localUsername(), echo)));
                notifyPartyChat(info);
            }
        }, e -> {
            finished(done, false);
            reportError("send that message", e);
        });
    }

    private void sendGroupPayload(String groupId, String payload) {
        runAsync(() -> {
            groupChats.sendPayload(groupId, payload);
            PartyInfo info = groupChats.info(groupId);
            if (info != null) {
                notifyPartyChat(info);
            }
        }, e -> reportError("change that message", e));
    }

    public void editGroupMessage(String groupId, String chatId, String newText) {
        String text = newText == null ? "" : newText.trim();
        if (chatId != null && !text.isEmpty()) {
            sendGroupPayload(groupId, ChatPayload.edit(ChatPayload.newId(), chatId, text));
        }
    }

    public void deleteGroupMessage(String groupId, String chatId) {
        if (chatId != null) {
            sendGroupPayload(groupId, ChatPayload.delete(ChatPayload.newId(), chatId));
        }
    }

    public void setGroupPinned(String groupId, String lineId, boolean on) {
        if (lineId != null) {
            sendGroupPayload(groupId, ChatPayload.pin(ChatPayload.newId(), lineId, on));
        }
    }

    public void inviteFriendToGroup(String groupId, UUID friendUuid, Runnable onDone) {
        if (!rateOk("invite", 6, 30_000L)) {
            return;
        }
        PartyInfo group = groupChats.info(groupId);
        if (group == null || group.members().contains(friendUuid)) {
            return;
        }
        if (!group.canInvite(PlayerIdentity.localUuid())) {
            notice("Can't invite", "You can't invite people to this group.");
            return;
        }
        runAsync(() -> {
            UserRecord target = recordFor(friendUuid);
            String denied = target == null ? null : denialFor(target, target.partyInvitePolicy(), "invites");
            if (denied != null) {
                Platform.get().toast("Can't send invite", denied);
                throw new IOException(denied);
            }
            PublicKey publicKey = keyFor(friendUuid);
            if (publicKey == null) {
                throw new IOException("Don't have that player's public key yet - try again in a moment.");
            }
            backend.inviteToParty(group, friendUuid, publicKey);
            groupChats.touch(groupId);
            String inviteeName = nameOf(friendUuid);
            runOnClientThread(() -> {
                notice("Group invite sent", "Invited " + inviteeName + " to " + group.displayName() + ".");
                onDone.run();
            });
        }, e -> reportError("send that invite", e));
    }

    public void leaveGroup(String groupId, Runnable onDone) {
        PartyInfo group = groupChats.info(groupId);
        runAsync(() -> {
            groupChats.leaveNow(groupId);
            if (group != null) {
                notifyPartyMembers(group);
            }
            runOnClientThread(onDone);
        }, e -> reportError("leave that group chat", e));
    }

    public void kickFromGroup(String groupId, UUID member, Runnable onDone) {
        PartyInfo group = groupChats.info(groupId);
        if (group == null || !PlayerIdentity.localUuid().equals(group.leaderUuid())) {
            notice("Can't do that", "Only the group's leader can remove people.");
            return;
        }
        runAsync(() -> {
            groupChats.kickNow(groupId, member);
            backend.signals().bump(member, "party");
            runOnClientThread(onDone);
        }, e -> reportError("remove that player", e));
    }

    public void makeGroupLeader(String groupId, UUID member, Runnable onDone) {
        PartyInfo group = groupChats.info(groupId);
        if (group == null || !PlayerIdentity.localUuid().equals(group.leaderUuid())) {
            notice("Can't do that", "Only the group's leader can do that.");
            return;
        }
        runAsync(() -> {
            groupChats.makeLeaderNow(groupId, member);
            notifyPartyMembers(group);
            runOnClientThread(onDone);
        }, e -> reportError("hand over the group", e));
    }

    public GroupChats groups() {
        return groupChats;
    }

    public String displayNameOf(UUID uuid) {
        return nameOf(uuid);
    }

    public void savePartyLook(String partyId, String icon, int color, Runnable onDone) {
        runAsync(() -> {
            backend.updatePartyLook(partyId, icon, color);
            refreshAfterLookChange(partyId);
            runOnClientThread(onDone);
        }, e -> reportError("change the icon", e));
    }

    public void renameGroup(String groupId, String name, Runnable onDone) {
        runAsync(() -> {
            backend.renameGroup(groupId, name);
            refreshAfterLookChange(groupId);
            runOnClientThread(onDone);
        }, e -> reportError("rename the group", e));
    }

    private void refreshAfterLookChange(String partyId) throws Exception {
        PartyInfo mine = currentParty;
        if (mine != null && mine.partyId().equals(partyId)) {
            currentParty = backend.getParty(partyId);
            notifyPartyMembers(currentParty);
        } else {
            groupChats.refreshOne(partyId);
            PartyInfo group = groupChats.info(partyId);
            if (group != null) {
                notifyPartyMembers(group);
            }
        }
    }

    public UserSettings settings() {
        return settings;
    }

    private void loadSettings() {
        try {
            String local = LocalKeyStore.get().settingsJson();
            if (local != null) {
                settings = UserSettings.fromJson(local);
            }
        } catch (RuntimeException ignored) {
        }
        try {
            String remote = backend.getUserSettingsJson();
            if (remote != null) {
                settings = UserSettings.fromJson(remote);
                LocalKeyStore.get().saveSettingsJson(remote);
            }
            parental.applyTo(settings);
            UserSettings current = settings;
            backend.publishPolicies(current.friendRequests.name(), current.messages.name(),
                    current.partyInvites.name(), current.gameInvites.name());
        } catch (Exception e) {
            System.err.println("[" + HearthConstants.MOD_NAME + "] Couldn't load your settings: " + e);
        }
        parental.applyTo(settings);
        publishHostingState();
    }

    public void saveSettings() {
        parental.applyTo(settings);
        UserSettings snapshot = settings;
        String json = snapshot.toJson();
        LocalKeyStore.get().saveSettingsJson(json);
        runAsync(() -> {
            backend.saveUserSettingsJson(json);
            backend.publishPolicies(snapshot.friendRequests.name(), snapshot.messages.name(),
                    snapshot.partyInvites.name(), snapshot.gameInvites.name());
        }, e -> reportError("save your settings", e));
    }

    public void setAllowJoinWithoutInvite(boolean allow) {
        settings.allowJoinWithoutInvite = allow;
        saveSettings();
        publishHostingState();
    }

    private void publishHostingState() {
        applyPresenceOptions();
        boolean visible = hostingJoinable && settings.allowJoinWithoutInvite;
        String address = visible ? hostingAddress : null;
        boolean hosting = hostingJoinable;
        runAsync(() -> {
            backend.setHosting(visible, address);
            backend.setHostMods(hosting ? Platform.get().hostedModEntries() : Compat.listOf());
            notifyFriends();
        }, e -> {   });
    }

    public void onJoinFailed(UUID hostUuid, String hostName) {
        runAsync(() -> {
            List<String> missing = Platform.get().missingMods(backend.getHostMods(hostUuid));
            if (missing.isEmpty()) {
                return;
            }
            String names = String.join(", ", missing);
            Platform.get().toast("Couldn't join " + hostName, "You're missing: " + names);
            backend.reportJoinFailure(hostUuid, missing);
            backend.signals().bump(hostUuid, "joinfail");
        }, e -> {   });
    }

    private void deliverOutbox() {
        long now = System.currentTimeMillis();
        if (now - lastOutboxMillis < 60_000) {
            return;
        }
        lastOutboxMillis = now;
        try {
            for (Outbox.Entry entry : outbox.entries()) {
                if (now - entry.at() > 30L * 24 * 3600 * 1000) {
                    outbox.remove(entry);
                    continue;
                }
                UUID uuid = UUID.fromString(entry.uuid());
                UserRecord user = backend.getUser(uuid);
                if (user == null || user.publicKeyBase64() == null) {
                    continue;
                }
                PublicKey key = keyFor(uuid);
                if (key == null) {
                    continue;
                }
                if (!isFriend(uuid) && denialFor(user, user.messagePolicy(), "messages") != null) {
                    outbox.remove(entry);
                    continue;
                }
                backend.sendDirectMessage(uuid, key, ChatPayload.message(entry.chatId(), entry.text(), null, null));
                outbox.remove(entry);
            }
        } catch (Exception e) {
        }
    }

    private volatile long lastJoinFailureCheckMillis;

    private void checkJoinFailures() {
        long now = System.currentTimeMillis();
        if (!hostingJoinable || now - lastJoinFailureCheckMillis < 5_000) {
            return;
        }
        lastJoinFailureCheckMillis = now;
        try {
            for (SocialBackend.JoinFailure failure : backend.pendingJoinFailures()) {
                String names = String.join(", ", failure.missing());
                Platform.get().toast(failure.joinerName() + " couldn't join", "They're missing: " + names);
                backend.deleteJoinFailure(failure.id());
            }
        } catch (Exception e) {
        }
    }

    public String joinAddressFor(UserRecord player) {
        if (player.joinable() && player.joinAddress() != null && !player.joinAddress().isEmpty()) {
            return player.joinAddress();
        }
        return invitedJoinAddress(player.uuid());
    }

    private String invitedJoinAddress(UUID from) {
        ReceivedAddress received = receivedGameAddresses.get(from);
        if (received != null && System.currentTimeMillis() - received.atMillis() < 15 * 60_000L) {
            return received.address();
        }
        return null;
    }

    public String filtered(String text) {
        return ProfanityFilter.filter(text, settings.profanity);
    }

    public List<OtherChat> otherChats() {
        List<OtherChat> list = new ArrayList<>();
        synchronized (otherChats) {
            for (Map.Entry<UUID, String> entry : otherChats.entrySet()) {
                list.add(new OtherChat(entry.getKey(), entry.getValue()));
            }
        }
        java.util.Collections.reverse(list);
        list.sort(java.util.Comparator.<OtherChat>comparingLong(chat -> -lastChatMillis(chat.uuid())));
        return list;
    }

    public int unreadOtherChatsCount() {
        int total = 0;
        for (OtherChat chat : otherChats()) {
            total += unreadDirectCount(chat.uuid());
        }
        return total;
    }

    public UserRecord otherChatRecord(UUID uuid) {
        return otherChatRecords.get(uuid);
    }

    private void rememberOtherChat(UUID uuid, String name) {
        if (uuid.equals(PlayerIdentity.localUuid()) || isFriend(uuid)) {
            return;
        }
        synchronized (otherChats) {
            otherChats.remove(uuid);
            otherChats.put(uuid, name != null ? name : "Unknown");
        }
        persistBadges();
    }

    private void rememberOtherChat(UserRecord record) {
        otherChatRecords.put(record.uuid(), record);
        rememberOtherChat(record.uuid(), record.username());
    }

    public void removeOtherChat(UUID uuid) {
        synchronized (otherChats) {
            otherChats.remove(uuid);
        }
        persistBadges();
    }

    public void openOtherChat(String username, Consumer<UserRecord> onOpened, Consumer<String> onError) {
        runAsync(() -> {
            UserRecord target = backend.lookupUserByUsername(username);
            String problem = null;
            if (target == null) {
                MojangLookup.Profile profile = backend.mojangProfile(username);
                if (profile == null) {
                    problem = "No Minecraft player named '" + username + "'.";
                } else {
                    target = new UserRecord(profile.uuid(), profile.name(), null, Presence.OFFLINE, false, "", 0L, null,
                            "EVERYONE", "EVERYONE", "FRIENDS", "FRIENDS");
                }
            }
            if (problem != null) {
            } else if (target.uuid().equals(PlayerIdentity.localUuid())) {
                problem = "You can't open a chat with yourself.";
            } else if (!isFriend(target.uuid())) {
                problem = denialFor(target, target.messagePolicy(), "messages");
            }
            if (problem != null) {
                String message = problem;
                runOnClientThread(() -> {
                    Platform.get().toast("Can't open that chat", message);
                    onError.accept(message);
                });
                return;
            }
            if (!isFriend(target.uuid())) {
                rememberOtherChat(target);
            }
            UserRecord opened = target;
            otherChatRecords.put(opened.uuid(), opened);
            runOnClientThread(() -> onOpened.accept(opened));
        }, e -> reportError("open that chat", e));
    }

    private boolean isFriend(UUID uuid) {
        List<UUID> friends = cachedFriendUuids;
        return (friends != null && friends.contains(uuid)) || friendCache.containsKey(uuid);
    }

    private boolean hasMutualFriend(UUID other) {
        Long checkedAt = mutualFriendCheckedAt.get(other);
        if (checkedAt != null && System.currentTimeMillis() - checkedAt < 600_000L) {
            return mutualFriendCache.getOrDefault(other, false);
        }
        boolean result = false;
        try {
            List<UUID> mine = cachedFriendUuids;
            if (mine != null) {
                for (UUID theirFriend : backend.listFriendsOf(other)) {
                    if (mine.contains(theirFriend)) {
                        result = true;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            result = false;
        }
        mutualFriendCache.put(other, result);
        mutualFriendCheckedAt.put(other, System.currentTimeMillis());
        return result;
    }

    private boolean inAudience(UserSettings.Audience audience, UUID other) {
        switch (audience) {
            case EVERYONE: return true;
            case NOBODY: return false;
            case FRIENDS: return isFriend(other);
            case PARTY_MEMBERS: {
                PartyInfo party = currentParty;
                return party != null && party.members().contains(other);
            }
            case FRIENDS_OF_FRIENDS: return isFriend(other) || hasMutualFriend(other);
        }
        throw new IllegalStateException("Unhandled: " + (audience));
    }

    private boolean allowsIncoming(UserSettings.Audience ourSetting, UUID sender) {
        return inAudience(ourSetting, sender);
    }

    private String denialFor(UserRecord target, String theirPolicyName, String what) {
        UserSettings.Audience theirPolicy = UserSettings.Audience.parse(theirPolicyName, UserSettings.Audience.EVERYONE);
        if (inAudience(theirPolicy, target.uuid())) {
            return null;
        }
        String thing;
        switch (what) {
            case "friend requests": thing = "a friend request"; break;
            case "game invites": thing = "a game invite"; break;
            case "guild invites": thing = "a guild invite"; break;
            default: thing = what; break;
        }
        return "You cannot send " + target.username() + " " + thing + ".";
    }

    private UserRecord recordFor(UUID uuid) {
        UserRecord cached = friendCache.get(uuid);
        if (cached != null) {
            return cached;
        }
        UserRecord known = otherChatRecords.get(uuid);
        if (known != null && known.publicKeyBase64() != null) {
            return known;
        }
        try {
            UserRecord fetched = backend.getUser(uuid);
            if (fetched != null) {
                otherChatRecords.put(uuid, fetched);
            }
            return fetched != null ? fetched : known;
        } catch (Exception e) {
            return null;
        }
    }

    private PublicKey keyFor(UUID uuid) {
        PublicKey key = publicKeyCache.get(uuid);
        if (key != null) {
            return key;
        }
        UserRecord record = recordFor(uuid);
        if (record != null && record.publicKeyBase64() != null) {
            key = CryptoBox.decodePublicKey(record.publicKeyBase64());
            publicKeyCache.put(uuid, key);
        }
        return key;
    }

    private volatile long lastUpdateCheckMillis;
    private volatile boolean updateAvailable;
    private volatile boolean updateAnnounced;

    public boolean updateAvailable() {
        return updateAvailable;
    }

    private void checkForUpdateIfDue() {
        long now = System.currentTimeMillis();
        if (now - lastUpdateCheckMillis < 6 * 3_600_000L) {
            return;
        }
        lastUpdateCheckMillis = now;
        try {
            updateAvailable = backend.latestBuild() > HearthConstants.BUILD;
        } catch (IOException | InterruptedException | RuntimeException ignored) {
            return;
        }
        if (updateAvailable && !updateAnnounced) {
            updateAnnounced = true;
            notice("Update Hearth", "A newer version of Hearth is out. Some things may not work until you update.");
        }
    }

    private void notice(String title, String text) {
        runOnClientThread(() -> Platform.get().toast(title, text));
    }

    private static final String SERVER_PROBLEM = "Hearth is having trouble connecting you to our servers. "
            + "Please contact the Hearth admins to get this fixed as soon as possible.";
    private volatile long lastServerProblemMillis;

    private void showServerProblem() {
        long now = System.currentTimeMillis();
        if (now - lastServerProblemMillis < 120_000L) {
            return;
        }
        lastServerProblemMillis = now;
        tellSelf("\u00a7c" + SERVER_PROBLEM);
    }

    private void unlockChat() {
        lockTarget = LockTarget.NONE;
        lockedFriendUuid = null;
        lockedGroupId = null;
        tellSelf("Chat messages will now go to the server.");
    }

    private void tellSelf(final String message) {
        runOnClientThread(new Runnable() {
            @Override
            public void run() {
                if (Platform.get().inWorld()) {
                    Platform.get().chatLine(HearthConstants.CHAT_PREFIX + message);
                }
            }
        });
    }

    private static String chatSafe(String text) {
        return text == null ? "" : text.replace("\u00a7", "").replace('\n', ' ').replace('\r', ' ');
    }

    private List<ChatPiece> guildLine(String sender, String message) {
        return Compat.listOf(
                new ChatPiece("\u00a73Guild", "\u00a77This message came from Hearth, not the server.\n\u00a77Click to open your guild chat.", "/hearth open guild"),
                ChatPiece.plain("\u00a73 > " + sender + "\u00a7f: " + chatSafe(message)));
    }

    private List<ChatPiece> groupLine(PartyInfo group, String sender, String message) {
        return Compat.listOf(
                new ChatPiece("\u00a73" + group.badge(null),
                        "\u00a77This message came from Hearth, not the server.\n\u00a77Group chat: " + chatSafe(group.displayName())
                                + "\n\u00a77Click to open it.", "/hearth open group " + group.partyId()),
                ChatPiece.plain("\u00a73 > " + sender + "\u00a7f: " + chatSafe(message)));
    }

    private List<ChatPiece> directLine(boolean incoming, UUID friend, String name, String message, String note) {
        List<ChatPiece> pieces = new ArrayList<>();
        pieces.add(new ChatPiece("\u00a73" + (incoming ? "From " : "To ") + name,
                "\u00a77A private message sent through Hearth, not the server.\n\u00a77Click to open your chat with " + name + ".",
                "/hearth open dm " + friend));
        pieces.add(ChatPiece.plain("\u00a7f: " + chatSafe(message) + (note == null ? "" : note)));
        return pieces;
    }

    private void showInChat(List<ChatPiece> pieces) {
        if (Platform.get().inWorld()) {
            Platform.get().chatPieces(pieces);
        }
    }

    private void announceNewGroupMessages(List<GroupChats.Announcement> list) {
        Map<String, List<GroupChats.Announcement>> byGroup = new LinkedHashMap<>();
        for (GroupChats.Announcement item : list) {
            byGroup.computeIfAbsent(item.groupId(), k -> new ArrayList<>()).add(item);
        }
        for (Map.Entry<String, List<GroupChats.Announcement>> entry : byGroup.entrySet()) {
            PartyInfo group = groupChats.info(entry.getKey());
            if (group == null || isMuted("G:" + entry.getKey())) {
                continue;
            }
            List<GroupChats.Announcement> items = entry.getValue();
            if (items.size() <= 3) {
                boolean first = true;
                for (GroupChats.Announcement item : items) {
                    String sender = nameOf(item.from());
                    String shown = filtered(item.text());
                    deliver(UserSettings.NotificationType.GROUP_MESSAGE, item.from(), groupLine(group, sender, shown),
                            group.displayName() + ": " + sender, shown, first);
                    first = false;
                }
            } else {
                String summary = items.size() + " new messages";
                deliver(UserSettings.NotificationType.GROUP_MESSAGE, null, groupLine(group, "\u00a77" + summary, "open the Hearth menu to read them."),
                        group.displayName(), summary, true);
            }
        }
    }

    private void notifyEvent(UserSettings.NotificationType type, UUID from, String source, String message) {
        deliver(type, from, "\u00a7e" + source + "\u00a77: \u00a7f" + message, source, message, true);
    }

    private static boolean isChatNotification(UserSettings.NotificationType type) {
        return type == UserSettings.NotificationType.DIRECT_MESSAGE
                || type == UserSettings.NotificationType.PARTY_MESSAGE
                || type == UserSettings.NotificationType.GROUP_MESSAGE;
    }

    private boolean beingViewed(UserSettings.NotificationType type, UUID from) {
        MenuView view = menuView;
        if (!view.open()) {
            return false;
        }
        switch (type) {
            case DIRECT_MESSAGE: return from != null && from.equals(openDirectChatUuid);
            case PARTY_MESSAGE: return partyChatOpen;
            case FRIEND_REQUEST: return view.friendRequests();
            case PARTY_INVITE: return view.partyInvites();
            case FRIEND_ONLINE:
            case FRIEND_ACCEPTED: return view.friendsList();
            case PARTY_MEMBER_JOINED:
            case PARTY_MEMBER_LEFT: return view.partyMembers();
            default: return false;
        }
    }

    private void deliver(UserSettings.NotificationType type, UUID from, String chatText, String toastTitle,
                         String toastBody, boolean sound) {
        deliver(type, from, Compat.listOf(ChatPiece.plain(HearthConstants.CHAT_PREFIX + chatText)), toastTitle, toastBody, sound);
    }

    public String chatKey(String conversation) {
        if (conversation == null) {
            return null;
        }
        if (conversation.startsWith("dm-")) {
            return "D:" + conversation.substring(3);
        }
        if (conversation.startsWith("group-")) {
            return "G:" + conversation.substring(6);
        }
        return currentParty == null ? null : "P:" + currentParty.partyId();
    }

    public boolean mayMuteChats() {
        return !parental.isLocked(ParentalControls.Control.NO_MUTING);
    }

    public boolean isMuted(String key) {
        return key != null && mayMuteChats() && settings.mutedChats.contains(key);
    }

    public void toggleMute(String key) {
        if (key == null || !mayMuteChats()) {
            return;
        }
        if (!settings.mutedChats.remove(key)) {
            settings.mutedChats.add(key);
        }
        saveSettings();
    }

    private void deliver(UserSettings.NotificationType type, UUID from, List<ChatPiece> chatPieces, String toastTitle,
                         String toastBody, boolean sound) {
        if ((type == UserSettings.NotificationType.DIRECT_MESSAGE && from != null && isMuted("D:" + from))
                || (type == UserSettings.NotificationType.PARTY_MESSAGE && isMuted(chatKey("party")))) {
            return;
        }
        UserSettings.Style style = settings.styleFor(type, from);
        if (!style.notify || beingViewed(type, from)
                || (localPresence() == Presence.DO_NOT_DISTURB && !style.throughDnd)) {
            return;
        }
        runOnClientThread(() -> {
            show(type, style, chatPieces, toastTitle, toastBody);
            if (sound) {
                playSound(style);
            }
        });
    }

    private void show(UserSettings.NotificationType type, UserSettings.Style style, List<ChatPiece> chatPieces, String toastTitle,
                      String toastBody) {
        boolean inWorld = Platform.get().inWorld();
        UserSettings.Display display = style.display;
        boolean chat = inWorld && (display == UserSettings.Display.CHAT || display == UserSettings.Display.BOTH
                || (display == UserSettings.Display.AUTO && isChatNotification(type)));
        boolean popup = display == UserSettings.Display.POPUP || display == UserSettings.Display.BOTH
                || (display != UserSettings.Display.NONE && !chat);
        if (chat) {
            Platform.get().chatPieces(chatPieces);
        }
        if (popup) {
            Platform.get().toast(toastTitle, toastBody);
        }
    }

    private void playSound(UserSettings.Style style) {
        if (style.soundOn) {
            Platform.get().playSound(style.sound, style.pitch, style.volume * settings.masterVolume);
        }
    }

    public void previewNotification(UserSettings.NotificationType type, UUID from) {
        runOnClientThread(() -> {
            UserSettings.Style style = settings.styleFor(type, from);
            show(type, style, Compat.listOf(ChatPiece.plain(HearthConstants.CHAT_PREFIX + "Example: " + type.label())), type.label(),
                    "This is an example.");
            playSound(style);
        });
    }

    private void finished(java.util.function.Consumer<Boolean> done, boolean delivered) {
        if (done != null) {
            runOnClientThread(() -> done.accept(delivered));
        }
    }

    private void reportError(String action, Exception e) {
        if (e instanceof BannedException) {
            banned = true;
            Platform.get().toast("Banned", FirebaseConfig.BAN_MESSAGE);
            tellSelf("\u00a7c" + FirebaseConfig.BAN_MESSAGE);
            return;
        }
        SocialBackend.BlockedException blockedBy;
        if ((e instanceof SocialBackend.BlockedException && (blockedBy = (SocialBackend.BlockedException) e) != null)) {
            String name = blockedBy.targetName();
            if (name == null || Compat.isBlank(name)) {
                name = blockedBy.target() == null ? null : nameOf(blockedBy.target());
            }
            String text = (name == null || Compat.isBlank(name) || name.equals("Unknown") ? "That player" : name)
                    + " has you blocked, so you can't do this.";
            Platform.get().toast("Blocked", text);
            tellSelf("\u00a7c" + text);
            return;
        }
        logBackgroundProblem("Couldn't " + action, e);
        Platform.get().toast("Couldn't " + action, "Hearth is having trouble connecting you to our servers.");
        showServerProblem();
    }

    private String describeError(Exception e) {
        String message = e.getMessage();
        return message != null ? message : e.getClass().getSimpleName();
    }
}
