package caldoris.hearth.backend;

import caldoris.hearth.util.Compat;
import java.util.List;
import java.util.UUID;

public final class SocialModels {
    private SocialModels() {
    }

    public enum Presence {
        ONLINE, DO_NOT_DISTURB, OFFLINE;

        public String display() {
            switch (this) {
                case ONLINE: return "Online";
                case DO_NOT_DISTURB: return "Do Not Disturb";
                case OFFLINE: return "Offline";
            }
            throw new IllegalStateException("Unhandled: " + (this));
        }
    }

    public static final class UserRecord {
        private final UUID uuid;
        private final String username;
        private final String publicKeyBase64;
        private final Presence presence;
        private final boolean joinable;
        private final String joinAddress;
        private final long lastSeenMillis;
        private final String currentPartyId;
        private final String friendRequestPolicy;
        private final String messagePolicy;
        private final String partyInvitePolicy;
        private final String gameInvitePolicy;
        private final String playingWhere;
        private final long offlineSinceMillis;
        private final boolean hideLastSeen;

        public UserRecord(UUID uuid, String username, String publicKeyBase64, Presence presence, boolean joinable, String joinAddress, long lastSeenMillis, String currentPartyId, String friendRequestPolicy, String messagePolicy, String partyInvitePolicy, String gameInvitePolicy) {
            this(uuid, username, publicKeyBase64, presence, joinable, joinAddress, lastSeenMillis, currentPartyId, friendRequestPolicy,
                    messagePolicy, partyInvitePolicy, gameInvitePolicy, "", 0L, false);
        }

        public UserRecord(UUID uuid, String username, String publicKeyBase64, Presence presence, boolean joinable, String joinAddress, long lastSeenMillis, String currentPartyId, String friendRequestPolicy, String messagePolicy, String partyInvitePolicy, String gameInvitePolicy, String playingWhere, long offlineSinceMillis, boolean hideLastSeen) {
            this.playingWhere = playingWhere == null ? "" : playingWhere;
            this.offlineSinceMillis = offlineSinceMillis;
            this.hideLastSeen = hideLastSeen;
            this.uuid = uuid;
            this.username = username;
            this.publicKeyBase64 = publicKeyBase64;
            this.presence = presence;
            this.joinable = joinable;
            this.joinAddress = joinAddress;
            this.lastSeenMillis = lastSeenMillis;
            this.currentPartyId = currentPartyId;
            this.friendRequestPolicy = friendRequestPolicy;
            this.messagePolicy = messagePolicy;
            this.partyInvitePolicy = partyInvitePolicy;
            this.gameInvitePolicy = gameInvitePolicy;
        }

        public UUID uuid() { return uuid; }

        public String username() { return username; }

        public String publicKeyBase64() { return publicKeyBase64; }

        public Presence presence() { return presence; }

        public boolean joinable() { return joinable; }

        public String joinAddress() { return joinAddress; }

        public long lastSeenMillis() { return lastSeenMillis; }

        public String currentPartyId() { return currentPartyId; }

        public String friendRequestPolicy() { return friendRequestPolicy; }

        public String messagePolicy() { return messagePolicy; }

        public String partyInvitePolicy() { return partyInvitePolicy; }

        public String gameInvitePolicy() { return gameInvitePolicy; }

        public String playingWhere() { return playingWhere; }

        public long offlineSinceMillis() { return offlineSinceMillis; }

        public boolean hideLastSeen() { return hideLastSeen; }

        public UserRecord withPresence(Presence newPresence, long newLastSeenMillis, Boolean newJoinable, String newJoinAddress) {
            return new UserRecord(uuid, username, publicKeyBase64, newPresence,
                    newJoinable == null ? joinable : newJoinable, newJoinAddress == null ? joinAddress : newJoinAddress, newLastSeenMillis,
                    currentPartyId, friendRequestPolicy, messagePolicy, partyInvitePolicy, gameInvitePolicy, playingWhere, offlineSinceMillis, hideLastSeen);
        }

        public UserRecord withLive(RealtimeSignals.PresenceInfo info) {
            return new UserRecord(uuid, username, publicKeyBase64, Presence.valueOf(info.state()),
                    info.joinable() == null ? joinable : info.joinable(), info.joinAddress() == null ? joinAddress : info.joinAddress(),
                    info.lastSeen(), currentPartyId, friendRequestPolicy, messagePolicy, partyInvitePolicy, gameInvitePolicy,
                    info.where(), info.offlineSince(), info.hideSeen());
        }

        public Presence effectivePresence(long nowMillis, long staleAfterMillis) {
            if (presence != Presence.OFFLINE && nowMillis - lastSeenMillis > staleAfterMillis) {
                return Presence.OFFLINE;
            }
            return presence;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UserRecord)) return false;
            UserRecord that = (UserRecord) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(username, that.username) && java.util.Objects.equals(publicKeyBase64, that.publicKeyBase64) && java.util.Objects.equals(presence, that.presence) && joinable == that.joinable && java.util.Objects.equals(joinAddress, that.joinAddress) && lastSeenMillis == that.lastSeenMillis && java.util.Objects.equals(currentPartyId, that.currentPartyId) && java.util.Objects.equals(friendRequestPolicy, that.friendRequestPolicy) && java.util.Objects.equals(messagePolicy, that.messagePolicy) && java.util.Objects.equals(partyInvitePolicy, that.partyInvitePolicy) && java.util.Objects.equals(gameInvitePolicy, that.gameInvitePolicy);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, username, publicKeyBase64, presence, joinable, joinAddress, lastSeenMillis, currentPartyId, friendRequestPolicy, messagePolicy, partyInvitePolicy, gameInvitePolicy });
        }

        @Override
        public String toString() {
            return "UserRecord[" + "uuid=" + uuid + ", " + "username=" + username + ", " + "publicKeyBase64=" + publicKeyBase64 + ", " + "presence=" + presence + ", " + "joinable=" + joinable + ", " + "joinAddress=" + joinAddress + ", " + "lastSeenMillis=" + lastSeenMillis + ", " + "currentPartyId=" + currentPartyId + ", " + "friendRequestPolicy=" + friendRequestPolicy + ", " + "messagePolicy=" + messagePolicy + ", " + "partyInvitePolicy=" + partyInvitePolicy + ", " + "gameInvitePolicy=" + gameInvitePolicy + "]";
        }
    }

    public static final class FriendRequest {
        private final String requestId;
        private final UUID fromUuid;
        private final String fromUsername;
        private final UUID toUuid;
        private final String toUsername;
        private final long createdAtMillis;

        public FriendRequest(String requestId, UUID fromUuid, String fromUsername, UUID toUuid, String toUsername, long createdAtMillis) {
            this.requestId = requestId;
            this.fromUuid = fromUuid;
            this.fromUsername = fromUsername;
            this.toUuid = toUuid;
            this.toUsername = toUsername;
            this.createdAtMillis = createdAtMillis;
        }

        public String requestId() { return requestId; }

        public UUID fromUuid() { return fromUuid; }

        public String fromUsername() { return fromUsername; }

        public UUID toUuid() { return toUuid; }

        public String toUsername() { return toUsername; }

        public long createdAtMillis() { return createdAtMillis; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FriendRequest)) return false;
            FriendRequest that = (FriendRequest) o;
            return java.util.Objects.equals(requestId, that.requestId) && java.util.Objects.equals(fromUuid, that.fromUuid) && java.util.Objects.equals(fromUsername, that.fromUsername) && java.util.Objects.equals(toUuid, that.toUuid) && java.util.Objects.equals(toUsername, that.toUsername) && createdAtMillis == that.createdAtMillis;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { requestId, fromUuid, fromUsername, toUuid, toUsername, createdAtMillis });
        }

        @Override
        public String toString() {
            return "FriendRequest[" + "requestId=" + requestId + ", " + "fromUuid=" + fromUuid + ", " + "fromUsername=" + fromUsername + ", " + "toUuid=" + toUuid + ", " + "toUsername=" + toUsername + ", " + "createdAtMillis=" + createdAtMillis + "]";
        }
    }

    public static final class PartyInvite {
        private final String inviteId;
        private final String partyId;
        private final UUID fromUuid;
        private final String fromUsername;
        private final UUID toUuid;
        private final String wrappedKeyNonceBase64;
        private final String wrappedKeyCiphertextBase64;
        private final boolean autoAccept;
        private final PartyKind kind;
        private final String partyName;

        public PartyInvite(String inviteId, String partyId, UUID fromUuid, String fromUsername, UUID toUuid, String wrappedKeyNonceBase64, String wrappedKeyCiphertextBase64, boolean autoAccept, PartyKind kind, String partyName) {
            this.inviteId = inviteId;
            this.partyId = partyId;
            this.fromUuid = fromUuid;
            this.fromUsername = fromUsername;
            this.toUuid = toUuid;
            this.wrappedKeyNonceBase64 = wrappedKeyNonceBase64;
            this.wrappedKeyCiphertextBase64 = wrappedKeyCiphertextBase64;
            this.autoAccept = autoAccept;
            this.kind = kind;
            this.partyName = partyName;
        }

        public String inviteId() { return inviteId; }

        public String partyId() { return partyId; }

        public UUID fromUuid() { return fromUuid; }

        public String fromUsername() { return fromUsername; }

        public UUID toUuid() { return toUuid; }

        public String wrappedKeyNonceBase64() { return wrappedKeyNonceBase64; }

        public String wrappedKeyCiphertextBase64() { return wrappedKeyCiphertextBase64; }

        public boolean autoAccept() { return autoAccept; }

        public PartyKind kind() { return kind; }

        public String partyName() { return partyName; }

        public boolean isGroup() {
            return kind == PartyKind.GROUP;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PartyInvite)) return false;
            PartyInvite that = (PartyInvite) o;
            return java.util.Objects.equals(inviteId, that.inviteId) && java.util.Objects.equals(partyId, that.partyId) && java.util.Objects.equals(fromUuid, that.fromUuid) && java.util.Objects.equals(fromUsername, that.fromUsername) && java.util.Objects.equals(toUuid, that.toUuid) && java.util.Objects.equals(wrappedKeyNonceBase64, that.wrappedKeyNonceBase64) && java.util.Objects.equals(wrappedKeyCiphertextBase64, that.wrappedKeyCiphertextBase64) && autoAccept == that.autoAccept && java.util.Objects.equals(kind, that.kind) && java.util.Objects.equals(partyName, that.partyName);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { inviteId, partyId, fromUuid, fromUsername, toUuid, wrappedKeyNonceBase64, wrappedKeyCiphertextBase64, autoAccept, kind, partyName });
        }

        @Override
        public String toString() {
            return "PartyInvite[" + "inviteId=" + inviteId + ", " + "partyId=" + partyId + ", " + "fromUuid=" + fromUuid + ", " + "fromUsername=" + fromUsername + ", " + "toUuid=" + toUuid + ", " + "wrappedKeyNonceBase64=" + wrappedKeyNonceBase64 + ", " + "wrappedKeyCiphertextBase64=" + wrappedKeyCiphertextBase64 + ", " + "autoAccept=" + autoAccept + ", " + "kind=" + kind + ", " + "partyName=" + partyName + "]";
        }
    }

    public static final class BlockedPlayer {
        private final UUID uuid;
        private final String name;

        public BlockedPlayer(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BlockedPlayer)) return false;
            BlockedPlayer that = (BlockedPlayer) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name });
        }

        @Override
        public String toString() {
            return "BlockedPlayer[" + "uuid=" + uuid + ", " + "name=" + name + "]";
        }
    }

    public enum InviteMode {LEADER_ONLY, LEADER_AND_ADMINS, ANYONE}

    public enum PartyKind {PARTY, GROUP}

    public static final class PartyInfo {
        private final String partyId;
        private final List<UUID> members;
        private final InviteMode inviteMode;
        private final PartyKind kind;
        private final List<UUID> admins;
        private final String name;
        private final String icon;
        private final int color;
        private List<UUID> noParent = Compat.listOf();

        public PartyInfo withoutParentPermission(List<UUID> who) {
            noParent = who;
            return this;
        }

        public List<UUID> noParent() { return noParent; }

        public boolean canParent(UUID uuid) {
            return canModerate(uuid) && (uuid.equals(leaderUuid()) || !noParent.contains(uuid));
        }

        public PartyInfo(String partyId, List<UUID> members, InviteMode inviteMode, PartyKind kind, List<UUID> admins, String name, String icon, int color) {
            this.partyId = partyId;
            this.members = members;
            this.inviteMode = inviteMode;
            this.kind = kind;
            this.admins = admins;
            this.name = name;
            this.icon = icon;
            this.color = color;
        }

        public String partyId() { return partyId; }

        public List<UUID> members() { return members; }

        public InviteMode inviteMode() { return inviteMode; }

        public PartyKind kind() { return kind; }

        public List<UUID> admins() { return admins; }

        public String name() { return name; }

        public String icon() { return icon; }

        public int color() { return color; }

        public boolean canInvite(UUID uuid) {
            if (uuid == null || !members.contains(uuid)) {
                return false;
            }
            switch (inviteMode) {
                case ANYONE: return true;
                case LEADER_AND_ADMINS: return canModerate(uuid);
                case LEADER_ONLY: return uuid.equals(leaderUuid());
            }
            throw new IllegalStateException("Unhandled: " + (inviteMode));
        }

        public UUID leaderUuid() {
            return members.isEmpty() ? null : members.get(0);
        }

        public boolean isGroup() {
            return kind == PartyKind.GROUP;
        }

        public boolean isAdmin(UUID uuid) {
            return uuid != null && admins.contains(uuid);
        }

        public boolean canModerate(UUID uuid) {
            return uuid != null && (uuid.equals(leaderUuid()) || admins.contains(uuid));
        }

        public boolean isOrdinaryMember(UUID uuid) {
            return uuid != null && members.contains(uuid) && !canModerate(uuid);
        }

        public String badge(String shownName) {
            if (icon != null && !Compat.isBlank(icon)) {
                return icon;
            }
            return defaultBadge(shownName == null || Compat.isBlank(shownName) ? displayName() : shownName);
        }

        public static String defaultBadge(String shownName) {
            StringBuilder letters = new StringBuilder();
            for (String word : shownName.trim().split("\\s+")) {
                if (!word.isEmpty() && letters.length() < 4) {
                    letters.append(Character.toUpperCase(word.charAt(0)));
                }
            }
            return letters.length() == 0 ? "?" : letters.toString();
        }

        public String displayName() {
            return name == null || Compat.isBlank(name) ? (isGroup() ? "Group chat" : "Guild") : name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PartyInfo)) return false;
            PartyInfo that = (PartyInfo) o;
            return java.util.Objects.equals(partyId, that.partyId) && java.util.Objects.equals(members, that.members) && java.util.Objects.equals(inviteMode, that.inviteMode) && java.util.Objects.equals(kind, that.kind) && java.util.Objects.equals(admins, that.admins) && java.util.Objects.equals(name, that.name) && java.util.Objects.equals(icon, that.icon) && color == that.color && noParent.equals(that.noParent);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { partyId, members, inviteMode, kind, admins, name, icon, color });
        }

        @Override
        public String toString() {
            return "PartyInfo[" + "partyId=" + partyId + ", " + "members=" + members + ", " + "inviteMode=" + inviteMode + ", " + "kind=" + kind + ", " + "admins=" + admins + ", " + "name=" + name + ", " + "icon=" + icon + ", " + "color=" + color + "]";
        }
    }

    public static final class GameInvite {
        private final String inviteId;
        private final UUID fromUuid;
        private final String fromUsername;
        private final UUID toUuid;
        private final String joinAddress;

        public GameInvite(String inviteId, UUID fromUuid, String fromUsername, UUID toUuid, String joinAddress) {
            this.inviteId = inviteId;
            this.fromUuid = fromUuid;
            this.fromUsername = fromUsername;
            this.toUuid = toUuid;
            this.joinAddress = joinAddress;
        }

        public String inviteId() { return inviteId; }

        public UUID fromUuid() { return fromUuid; }

        public String fromUsername() { return fromUsername; }

        public UUID toUuid() { return toUuid; }

        public String joinAddress() { return joinAddress; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof GameInvite)) return false;
            GameInvite that = (GameInvite) o;
            return java.util.Objects.equals(inviteId, that.inviteId) && java.util.Objects.equals(fromUuid, that.fromUuid) && java.util.Objects.equals(fromUsername, that.fromUsername) && java.util.Objects.equals(toUuid, that.toUuid) && java.util.Objects.equals(joinAddress, that.joinAddress);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { inviteId, fromUuid, fromUsername, toUuid, joinAddress });
        }

        @Override
        public String toString() {
            return "GameInvite[" + "inviteId=" + inviteId + ", " + "fromUuid=" + fromUuid + ", " + "fromUsername=" + fromUsername + ", " + "toUuid=" + toUuid + ", " + "joinAddress=" + joinAddress + "]";
        }
    }

    public static final class IncomingDirectMessage {
        private final String messageId;
        private final UUID fromUuid;
        private final String plaintext;
        private final long createdAtMillis;
        private final String chatId;
        private final boolean edited;
        private final String replyId;
        private final String replyAuthor;
        private final String replyText;
        private final String imageId;
        private final int imageW;
        private final int imageH;

        public IncomingDirectMessage(String messageId, UUID fromUuid, String plaintext, long createdAtMillis, String chatId, boolean edited, String replyId, String replyAuthor, String replyText, String imageId, int imageW, int imageH) {
            this.messageId = messageId;
            this.fromUuid = fromUuid;
            this.plaintext = plaintext;
            this.createdAtMillis = createdAtMillis;
            this.chatId = chatId;
            this.edited = edited;
            this.replyId = replyId;
            this.replyAuthor = replyAuthor;
            this.replyText = replyText;
            this.imageId = imageId;
            this.imageW = imageW;
            this.imageH = imageH;
        }

        public String messageId() { return messageId; }

        public UUID fromUuid() { return fromUuid; }

        public String plaintext() { return plaintext; }

        public long createdAtMillis() { return createdAtMillis; }

        public String chatId() { return chatId; }

        public boolean edited() { return edited; }

        public String replyId() { return replyId; }

        public String replyAuthor() { return replyAuthor; }

        public String replyText() { return replyText; }

        public String imageId() { return imageId; }

        public int imageW() { return imageW; }

        public int imageH() { return imageH; }

        public IncomingDirectMessage(String messageId, UUID fromUuid, String plaintext, long createdAtMillis) {
            this(messageId, fromUuid, plaintext, createdAtMillis, null, false, null, null, null, null, 0, 0);
        }

        public IncomingDirectMessage withText(String text, boolean wasEdited) {
            return new IncomingDirectMessage(messageId, fromUuid, text, createdAtMillis, chatId, wasEdited,
                    replyId, replyAuthor, replyText, imageId, imageW, imageH);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof IncomingDirectMessage)) return false;
            IncomingDirectMessage that = (IncomingDirectMessage) o;
            return java.util.Objects.equals(messageId, that.messageId) && java.util.Objects.equals(fromUuid, that.fromUuid) && java.util.Objects.equals(plaintext, that.plaintext) && createdAtMillis == that.createdAtMillis && java.util.Objects.equals(chatId, that.chatId) && edited == that.edited && java.util.Objects.equals(replyId, that.replyId) && java.util.Objects.equals(replyAuthor, that.replyAuthor) && java.util.Objects.equals(replyText, that.replyText) && java.util.Objects.equals(imageId, that.imageId) && imageW == that.imageW && imageH == that.imageH;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { messageId, fromUuid, plaintext, createdAtMillis, chatId, edited, replyId, replyAuthor, replyText, imageId, imageW, imageH });
        }

        @Override
        public String toString() {
            return "IncomingDirectMessage[" + "messageId=" + messageId + ", " + "fromUuid=" + fromUuid + ", " + "plaintext=" + plaintext + ", " + "createdAtMillis=" + createdAtMillis + ", " + "chatId=" + chatId + ", " + "edited=" + edited + ", " + "replyId=" + replyId + ", " + "replyAuthor=" + replyAuthor + ", " + "replyText=" + replyText + ", " + "imageId=" + imageId + ", " + "imageW=" + imageW + ", " + "imageH=" + imageH + "]";
        }
    }

    public static final class IncomingPartyMessage {
        private final String messageId;
        private final String partyId;
        private final UUID fromUuid;
        private final String plaintext;
        private final long createdAtMillis;

        public IncomingPartyMessage(String messageId, String partyId, UUID fromUuid, String plaintext, long createdAtMillis) {
            this.messageId = messageId;
            this.partyId = partyId;
            this.fromUuid = fromUuid;
            this.plaintext = plaintext;
            this.createdAtMillis = createdAtMillis;
        }

        public String messageId() { return messageId; }

        public String partyId() { return partyId; }

        public UUID fromUuid() { return fromUuid; }

        public String plaintext() { return plaintext; }

        public long createdAtMillis() { return createdAtMillis; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof IncomingPartyMessage)) return false;
            IncomingPartyMessage that = (IncomingPartyMessage) o;
            return java.util.Objects.equals(messageId, that.messageId) && java.util.Objects.equals(partyId, that.partyId) && java.util.Objects.equals(fromUuid, that.fromUuid) && java.util.Objects.equals(plaintext, that.plaintext) && createdAtMillis == that.createdAtMillis;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { messageId, partyId, fromUuid, plaintext, createdAtMillis });
        }

        @Override
        public String toString() {
            return "IncomingPartyMessage[" + "messageId=" + messageId + ", " + "partyId=" + partyId + ", " + "fromUuid=" + fromUuid + ", " + "plaintext=" + plaintext + ", " + "createdAtMillis=" + createdAtMillis + "]";
        }
    }
}
