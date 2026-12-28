package caldoris.hearth.social;

import caldoris.hearth.util.Compat;
import caldoris.hearth.backend.SocialBackend;
import caldoris.hearth.backend.SocialModels.IncomingPartyMessage;
import caldoris.hearth.backend.SocialModels.PartyInfo;
import caldoris.hearth.backend.SocialModels.UserRecord;
import caldoris.hearth.crypto.CryptoBox;
import caldoris.hearth.identity.LocalKeyStore;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.social.SocialService.TranscriptLine;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class GroupChats {
    public static final class GroupView {
        private final PartyInfo info;
        private final int unread;

        public GroupView(PartyInfo info, int unread) {
            this.info = info;
            this.unread = unread;
        }

        public PartyInfo info() { return info; }

        public int unread() { return unread; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof GroupView)) return false;
            GroupView that = (GroupView) o;
            return java.util.Objects.equals(info, that.info) && unread == that.unread;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { info, unread });
        }

        @Override
        public String toString() {
            return "GroupView[" + "info=" + info + ", " + "unread=" + unread + "]";
        }
    }

    private static final long HISTORY_WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000;
    private static final long LIST_REFRESH_MILLIS = 300_000L;
    private final SocialBackend backend;
    private final Predicate<UUID> blocked;

    private final Map<String, PartyInfo> groups = new LinkedHashMap<>();
    private static final class Raw {
        private final String messageId;
        private final UUID from;
        private final ChatPayload.Parsed parsed;
        private final long atMillis;

        public Raw(String messageId, UUID from, ChatPayload.Parsed parsed, long atMillis) {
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
            if (!(o instanceof Raw)) return false;
            Raw that = (Raw) o;
            return java.util.Objects.equals(messageId, that.messageId) && java.util.Objects.equals(from, that.from) && java.util.Objects.equals(parsed, that.parsed) && atMillis == that.atMillis;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { messageId, from, parsed, atMillis });
        }

        @Override
        public String toString() {
            return "Raw[" + "messageId=" + messageId + ", " + "from=" + from + ", " + "parsed=" + parsed + ", " + "atMillis=" + atMillis + "]";
        }
    }

    private final Map<String, List<Raw>> raws = new HashMap<>();
    private final Map<String, List<TranscriptLine>> logs = new HashMap<>();
    private final Map<String, Set<String>> seenIds = new HashMap<>();
    private final Map<String, Long> cursors = new HashMap<>();
    private final Map<String, Long> lastPolled = new HashMap<>();
    private final Map<String, Long> activity = new HashMap<>();
    private final Map<String, Integer> unread = new HashMap<>();
    private final Map<String, List<TranscriptLine>> pending = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private volatile String openGroupId;
    private long lastListRefresh;
    private final long sessionStartMillis = System.currentTimeMillis();
    private final List<Announcement> announceBuffer = new ArrayList<>();
    private volatile java.util.function.Consumer<List<Announcement>> announcer;

    public static final class Announcement {
        private final String groupId;
        private final UUID from;
        private final String text;

        Announcement(String groupId, UUID from, String text) {
            this.groupId = groupId;
            this.from = from;
            this.text = text;
        }

        public String groupId() { return groupId; }

        public UUID from() { return from; }

        public String text() { return text; }
    }

    public void setAnnouncer(java.util.function.Consumer<List<Announcement>> announcer) {
        this.announcer = announcer;
    }

    public GroupChats(SocialBackend backend, Predicate<UUID> blocked) {
        this.backend = backend;
        this.blocked = blocked;
    }

    public synchronized List<GroupView> groups() {
        List<GroupView> list = new ArrayList<>();
        for (PartyInfo info : groups.values()) {
            list.add(new GroupView(info, unread.getOrDefault(info.partyId(), 0)));
        }
        list.sort((a, b) -> Long.compare(activity.getOrDefault(b.info().partyId(), 0L), activity.getOrDefault(a.info().partyId(), 0L)));
        return list;
    }

    public synchronized void markAllRead() {
        unread.clear();
    }

    public synchronized void touch(String groupId) {
        activity.put(groupId, System.currentTimeMillis());
    }

    public synchronized PartyInfo info(String groupId) {
        return groups.get(groupId);
    }

    public synchronized int unreadTotal() {
        int total = 0;
        for (int count : unread.values()) {
            total += count;
        }
        return total;
    }

    public synchronized List<TranscriptLine> transcript(String groupId) {
        List<TranscriptLine> lines = new ArrayList<>(logs.getOrDefault(groupId, Compat.listOf()));
        lines.removeIf(line -> !line.outgoing() && line.authorUuid() != null && isBlockedAuthor(line.authorUuid()));
        lines.addAll(pending.getOrDefault(groupId, Compat.listOf()));
        return lines;
    }

    private boolean isBlockedAuthor(String uuid) {
        try {
            return blocked.test(UUID.fromString(uuid));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public synchronized void setOpen(String groupId) {
        openGroupId = groupId;
        if (groupId != null) {
            unread.remove(groupId);
        }
    }

    public String openGroupId() {
        return openGroupId;
    }

    public void refreshGroupList(boolean force) throws Exception {
        long now = System.currentTimeMillis();
        if (!force && now - lastListRefresh < LIST_REFRESH_MILLIS) {
            return;
        }
        lastListRefresh = now;
        List<PartyInfo> latest = backend.listMyGroups();
        Set<String> latestIds = new HashSet<>();
        for (PartyInfo info : latest) {
            latestIds.add(info.partyId());
        }
        List<PartyInfo> usable = new ArrayList<>();
        for (PartyInfo info : latest) {
            if (ensureKey(info.partyId())) {
                usable.add(info);
            }
        }
        synchronized (this) {
            for (String gone : new ArrayList<>(groups.keySet())) {
                if (!latestIds.contains(gone)) {
                    forgetLocally(gone);
                }
            }
            for (PartyInfo info : usable) {
                PartyInfo before = groups.put(info.partyId(), info);
                if (before == null) {
                    activity.putIfAbsent(info.partyId(), System.currentTimeMillis());
                } else if (!before.members().equals(info.members())) {
                    activity.put(info.partyId(), System.currentTimeMillis());
                }
            }
        }
    }

    private boolean ensureKey(String groupId) {
        try {
            String saved = LocalKeyStore.get().partyKeyBase64(groupId);
            if (saved == null) {
                byte[] backedUp = backend.fetchPartyKeyBackup(groupId);
                if (backedUp == null) {
                    return false;
                }
                saved = CryptoBox.encodeKey(backedUp);
                LocalKeyStore.get().savePartyKey(groupId, saved);
            }
            backend.restorePartyKey(groupId, CryptoBox.decodeKey(saved));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void forgetLocally(String groupId) {
        groups.remove(groupId);
        logs.remove(groupId);
        raws.remove(groupId);
        seenIds.remove(groupId);
        cursors.remove(groupId);
        lastPolled.remove(groupId);
        activity.remove(groupId);
        unread.remove(groupId);
        pending.remove(groupId);
        if (groupId.equals(openGroupId)) {
            openGroupId = null;
        }
        LocalKeyStore.get().removePartyKey(groupId);
    }

    public void pollAll(boolean fullHistoryWindow) throws Exception {
        long now = System.currentTimeMillis();
        List<String> ids;
        synchronized (this) {
            ids = new ArrayList<>(groups.keySet());
        }
        for (String id : ids) {
            pollOne(id, now);
        }
    }

    private void pollOne(String groupId, long now) throws Exception {
        long since;
        synchronized (this) {
            since = cursors.getOrDefault(groupId, now - HISTORY_WINDOW_MILLIS);
            lastPolled.put(groupId, now);
        }
        List<IncomingPartyMessage> fetched = backend.pollPartyMessagesSince(groupId, since);
        if (fetched.isEmpty()) {
            return;
        }
        UUID me = PlayerIdentity.localUuid();
        for (IncomingPartyMessage message : fetched) {
            addRaw(groupId, message.messageId(), message.fromUuid(), message.plaintext(), message.createdAtMillis(), true);
        }
        List<Announcement> batch;
        synchronized (this) {
            batch = new ArrayList<>(announceBuffer);
            announceBuffer.clear();
        }
        java.util.function.Consumer<List<Announcement>> listener = announcer;
        if (listener != null && !batch.isEmpty()) {
            listener.accept(batch);
        }
    }

    private void addRaw(String groupId, String messageId, UUID from, String rawPlaintext, long atMillis, boolean fromNetwork) {
        UUID me = PlayerIdentity.localUuid();
        ChatPayload.Parsed parsed = ChatPayload.parse(rawPlaintext);
        if (parsed.kind() == ChatPayload.Kind.CHUNK) {
            if (parsed.image() != null) {
                ChatImageStore.storeChunk(parsed.refId(), parsed.image().width(), parsed.image().height(), parsed.text());
            }
            synchronized (this) {
                seenIds.computeIfAbsent(groupId, k -> new HashSet<>()).add(messageId);
                cursors.merge(groupId, atMillis, Math::max);
            }
            return;
        }
        if (parsed.image() != null) {
            ChatImageStore.storeBase64(parsed.image().id(), parsed.image().base64());
            parsed = new ChatPayload.Parsed(parsed.kind(), parsed.id(), parsed.refId(), parsed.text(), parsed.reply(),
                    new ChatPayload.Image(parsed.image().id(), parsed.image().width(), parsed.image().height(), null));
        }
        String author = from.equals(me) ? PlayerIdentity.localUsername() : nameOf(from);
        synchronized (this) {
            if (!seenIds.computeIfAbsent(groupId, k -> new HashSet<>()).add(messageId)) {
                return;
            }
            cursors.merge(groupId, atMillis, Math::max);
            activity.merge(groupId, atMillis, Math::max);
            names.put(from, author);
            List<Raw> list = raws.computeIfAbsent(groupId, k -> new ArrayList<>());
            int index = list.size();
            while (index > 0 && list.get(index - 1).atMillis() > atMillis) {
                index--;
            }
            list.add(index, new Raw(messageId, from, parsed, atMillis));
            rebuild(groupId);
            if (fromNetwork && parsed.kind() == ChatPayload.Kind.MESSAGE && !from.equals(me)
                    && !groupId.equals(openGroupId) && !blocked.test(from)) {
                unread.merge(groupId, 1, Integer::sum);
                if (atMillis >= sessionStartMillis) {
                    String shown = parsed.text() == null ? "" : parsed.text();
                    if (Compat.isBlank(shown) && parsed.image() != null) {
                        shown = "(picture)";
                    }
                    announceBuffer.add(new Announcement(groupId, from, shown));
                }
            }
        }
    }

    private void rebuild(String groupId) {
        UUID me = PlayerIdentity.localUuid();
        Map<String, TranscriptLine> lines = new LinkedHashMap<>();
        for (Raw raw : raws.getOrDefault(groupId, Compat.listOf())) {
            ChatPayload.Parsed parsed = raw.parsed();
            String author = names.getOrDefault(raw.from(), "Unknown");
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
        logs.put(groupId, new ArrayList<>(lines.values()));
    }

    private String nameOf(UUID uuid) {
        String cached = names.get(uuid);
        if (cached != null) {
            return cached;
        }
        try {
            UserRecord record = backend.getUser(uuid);
            if (record != null && record.username() != null) {
                names.put(uuid, record.username());
                return record.username();
            }
        } catch (Exception ignored) {
        }
        return "Unknown";
    }

    public String createNow(String name) throws Exception {
        String id = backend.createGroup(name);
        PartyInfo info = backend.getParty(id);
        synchronized (this) {
            if (info != null) {
                groups.put(id, info);
            }
            activity.put(id, System.currentTimeMillis());
        }
        return id;
    }

    public void joined(PartyInfo info) {
        if (info == null) {
            return;
        }
        synchronized (this) {
            groups.put(info.partyId(), info);
            activity.put(info.partyId(), System.currentTimeMillis());
        }
        ensureKey(info.partyId());
    }

    public void sendNow(String groupId, String text, ChatPayload.Reply reply, Path imageFile) throws Exception {
        String chatId = ChatPayload.newId();
        synchronized (this) {
            pending.computeIfAbsent(groupId, k -> new ArrayList<>()).add(new TranscriptLine(true, PlayerIdentity.localUsername(),
                    imageFile != null && Compat.isBlank(text) ? imageFile.getFileName().toString() : text, System.currentTimeMillis(), chatId, false,
                    PlayerIdentity.localUuid().toString(), reply == null ? null : reply.id(), reply == null ? null : reply.author(),
                    reply == null ? null : reply.text(), 0L, null, null, 0, 0));
        }
        try {
            ImageService.Prepared picture = imageFile == null ? null : ImageService.prepare(imageFile);
            ChatPayload.Image image = picture == null ? null : new ChatPayload.Image(picture.id(), picture.width(), picture.height(), null);
            if (picture != null) {
                List<String> pieces = picture.chunks();
                for (int i = 0; i < pieces.size(); i++) {
                    String piece = ChatPayload.chunk(ChatPayload.newId(), picture.id(), i, pieces.size(), pieces.get(i));
                    String pieceId = backend.sendPartyMessage(groupId, piece);
                    addRaw(groupId, pieceId, PlayerIdentity.localUuid(), piece, System.currentTimeMillis(), false);
                }
            }
            sendPayload(groupId, ChatPayload.message(chatId, text, reply, image));
        } finally {
            synchronized (this) {
                List<TranscriptLine> waiting = pending.get(groupId);
                if (waiting != null) {
                    waiting.removeIf(line -> chatId.equals(line.id()));
                }
            }
        }
    }

    public void sendPayload(String groupId, String payload) throws Exception {
        String messageId = backend.sendPartyMessage(groupId, payload);
        addRaw(groupId, messageId, PlayerIdentity.localUuid(), payload, System.currentTimeMillis(), false);
    }

    public void leaveNow(String groupId) throws Exception {
        backend.leaveParty(groupId);
        try {
            backend.deletePartyKeyBackup(groupId);
            backend.deletePartyReadMarker(groupId);
        } catch (Exception ignored) {
        }
        synchronized (this) {
            forgetLocally(groupId);
        }
    }

    public void kickNow(String groupId, UUID member) throws Exception {
        backend.kickFromParty(groupId, member);
        refreshOne(groupId);
    }

    public void makeLeaderNow(String groupId, UUID member) throws Exception {
        backend.transferLeadership(groupId, member);
        refreshOne(groupId);
    }

    public void refreshOne(String groupId) throws Exception {
        PartyInfo info = backend.getParty(groupId);
        synchronized (this) {
            if (info == null) {
                forgetLocally(groupId);
            } else {
                groups.put(groupId, info);
            }
        }
    }
}
