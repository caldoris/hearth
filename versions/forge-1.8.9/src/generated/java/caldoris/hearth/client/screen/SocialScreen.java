package caldoris.hearth.client.screen;


import caldoris.hearth.util.Compat;
import caldoris.hearth.platform.Platform;
import caldoris.hearth.client.HomeStyle;
import caldoris.hearth.client.CursorHover;
import caldoris.hearth.client.TextTools;
import caldoris.hearth.backend.SocialModels.*;
import caldoris.hearth.client.ChatPanel;
import caldoris.hearth.client.GuiCursor;
import caldoris.hearth.client.PlayerHeadIcon;
import caldoris.hearth.social.ChatPayload;
import caldoris.hearth.hosting.JoinHelper;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.client.NotificationSounds;
import caldoris.hearth.social.GroupChats;
import caldoris.hearth.social.ParentalControls;
import caldoris.hearth.social.SocialService;
import caldoris.hearth.social.UserSettings;
import caldoris.hearth.social.SocialService.TranscriptLine;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.AbstractWidget;
import caldoris.hearth.compat.Button;
import caldoris.hearth.compat.EditBox;
import caldoris.hearth.compat.GuiEventListener;
import caldoris.hearth.compat.Renderable;
import caldoris.hearth.compat.Screen;
import caldoris.hearth.compat.ConfirmLinkScreen;
import caldoris.hearth.compat.CharacterEvent;
import caldoris.hearth.compat.KeyEvent;
import caldoris.hearth.compat.MouseButtonEvent;
import caldoris.hearth.compat.Component;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class SocialScreen extends Screen {
    private static final int ROW_HEIGHT = 18;
    private enum ChatTarget {NONE, DIRECT, PARTY, GROUP}

    private final Screen parent;

    private ChatTarget chatTarget = ChatTarget.NONE;
    private String chatGroupId;
    private String groupPageId;
    private List<UserRecord> groupMembersResolved = new ArrayList<>();
    private UUID reportUuid;
    private String reportName = "";
    private String reportReasonText = "";
    private boolean reportIncludeChat = true;
    private String reportNote = "";
    private UUID chatFriendUuid;
    private String chatFriendName;
    private ChatPanel chatPanel;
    private int chatScroll = 0;
    private int lastKnownTranscriptSize = -1;
    private int tickCounter = 0;
    private int lastSignature = 0;
    private String startKind;
    private String startArg;

    public SocialScreen(Screen parent) {
        super(Component.literal("Hearth"));
        this.parent = parent;
    }

    public SocialScreen(Screen parent, String kind, String arg) {
        this(parent);
        this.startKind = kind;
        this.startArg = arg;
    }

    @Override
    protected void init() {
        SocialService.get().setSocialScreenOpen(true);
        String kind = startKind;
        startKind = null;
        if (kind != null) {
            openStartChat(kind, startArg);
        }
        rebuildAll();
    }

    private void openStartChat(String kind, String arg) {
        SocialService service = SocialService.get();
        if ("guild".equals(kind) && service.currentParty() != null) {
            openPartySidebar();
        } else if ("group".equals(kind) && arg != null && service.groups().info(arg) != null) {
            openGroupSidebar(arg);
        } else if ("dm".equals(kind) && arg != null) {
            try {
                UUID uuid = UUID.fromString(arg);
                String name = service.friendUsername(uuid);
                if (name != null) {
                    sidebarMode = SidebarMode.HOME;
                    openDirectChat(uuid, name);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (++tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        syncChatWithGuild();
        SocialService tickService = SocialService.get();
        if ((sidebarMode == SidebarMode.PARTY && tickService.currentParty() == null)
                || (sidebarMode == SidebarMode.GROUP && (sidebarGroupId == null || tickService.groups().info(sidebarGroupId) == null))) {
            sidebarMode = SidebarMode.HOME;
            rebuildAll();
            return;
        }
        refreshPanelMembers(false);
        if (chatTarget == ChatTarget.GROUP && SocialService.get().groups().info(chatGroupId) == null) {
            chatTarget = ChatTarget.NONE;
            chatGroupId = null;
        }

        if (stateSignature() != lastSignature) {
            rebuildAll();
        }
    }

    private void syncChatWithGuild() {
        if (SocialService.get().currentParty() == null && chatTarget == ChatTarget.PARTY) {
            chatTarget = ChatTarget.NONE;
        }
    }

    private int stateSignature() {
        SocialService service = SocialService.get();
        long now = SocialService.get().serverNowMillis();

        int friendsHash = 1;
        for (UserRecord friend : service.friendsSnapshot()) {
            friendsHash = 31 * friendsHash + Objects.hash(friend.uuid(), friend.username(),
                    friend.effectivePresence(now, SocialService.PRESENCE_STALE_AFTER_MILLIS),
                    friend.joinable(), friend.joinAddress());
        }

        int chatStatusHash = 1;
        for (SocialService.ChatEntry chat : service.allChats()) {
            UserRecord other = chat.friend() ? null : service.otherChatRecord(chat.uuid());
            chatStatusHash = 31 * chatStatusHash + (other == null ? 0 : other.effectivePresence(now, SocialService.PRESENCE_STALE_AFTER_MILLIS).ordinal() + 1);
        }

        PartyInfo party = service.currentParty();
        int partyHash = party == null ? 0
                : Objects.hash(party.partyId(), party.members(), party.inviteMode());

        return Objects.hash(settingsPage, chatTarget,
                confirm != null, confirmSecondsLeft(),
                service.friendsLoaded(), service.allChats().hashCode(), service.unreadOtherChatsCount(), currentTranscript().hashCode(), chatSeenAndDividerHash(), chatPanel == null ? 0 : chatPanel.inputHeight(), friendsHash, chatStatusHash,
                partyHash, service.totalUnreadDirectCount(), service.unreadPartyCount(),
                service.unseenFriendRequestCount(), service.unseenPartyInviteCount(),
                service.incomingRequestsSnapshot().size(), service.outgoingRequestsSnapshot().size(),
                service.incomingPartyInvitesSnapshot().size(), service.groups().groups().hashCode(), service.blockedSnapshot().size(),
                partyRoleHash());
    }

    private int partyRoleHash() {
        SocialService service = SocialService.get();
        PartyInfo party = service.currentParty();
        return Objects.hash(party == null ? 0 : Objects.hash(party.admins(), party.leaderUuid(), party.icon(), party.color()),
                sidebarMode, friendsOpen, friendsTab, friendsOnlineOnly, service.localPresence(),
                service.incomingPartyInvitesSnapshot().size(), panelMembers.size(), service.allChats().hashCode(), service.totalUnreadCount());
    }

    @Override
    public void removed() {
        SocialService.get().clearOpenChat();
        SocialService.get().setSocialScreenOpen(false);
        super.removed();
    }

    private void rebuildAll() {
        if (settingsBox != null) {
            settingsDraft = settingsBox.getValue();
        }
        if (listSearchBox != null) {
            searchTyping = listSearchBox.isFocused();
            listSearchBox = null;
        }
        boolean sidebarHadFocus = sidebarSearch != null && sidebarSearch.isFocused();

        if (settingsPage != SettingsPage.NONE) {
            SocialService.get().setOpenChat(null, false);
            SocialService.get().setMenuView(new SocialService.MenuView(true, false, false, false, false));
            clearWidgets();
            backPainters.clear();
            frontPainters.clear();
            zones.clear();
            staticPainters.clear();
            staticSidebar = true;
            buildSidebar();
            staticSidebar = false;
            staticPainters.addAll(backPainters);
            staticPainters.addAll(frontPainters);
            addFrozenChat();
            backPainters.clear();
            frontPainters.clear();
            zones.clear();
            this.setFocused(null);
            buildSettingsPage();
            if (confirm != null) {
                buildConfirm();
            }
            lastSignature = stateSignature();
            return;
        }

        SocialService.get().setOpenChat(chatTarget == ChatTarget.DIRECT ? chatFriendUuid : null, chatTarget == ChatTarget.PARTY);
        SocialService.get().groups().setOpen(chatTarget == ChatTarget.GROUP ? chatGroupId : null);

        SocialService.get().setMenuView(new SocialService.MenuView(true,
                friendsOpen && friendsTab == 0,
                friendsOpen && friendsTab == 1,
                false,
                !friendsOpen && sidebarMode == SidebarMode.PARTY));

        clearWidgets();
        this.setFocused(null);
        buildSidebar();
        buildChatRegion();
        if (sidebarHadFocus && sidebarSearch != null && !friendsOpen) {
            this.setFocused(sidebarSearch);
            if (chatPanel != null) {
                chatPanel.setFocused(false);
            }
        }
        if (chatPanel != null && chatPanel.isFocused() && chatTarget != ChatTarget.NONE) {
            this.setFocused(null);
        }
        if (confirm != null) {
            buildConfirm();
        }
        lastSignature = stateSignature();
    }

    private int midX0() {
        return sidebarW() + 8;
    }

    private int midWidth() {
        return this.width - midX0() - 6;
    }

    private List<AbstractWidget> sectionWidgets;

    private static final class Confirm {
        private final String title;
        private final List<String> lines;
        private final Runnable onYes;
        private final long openedAt;

        public Confirm(String title, List<String> lines, Runnable onYes, long openedAt) {
            this.title = title;
            this.lines = lines;
            this.onYes = onYes;
            this.openedAt = openedAt;
        }

        public String title() { return title; }

        public List<String> lines() { return lines; }

        public Runnable onYes() { return onYes; }

        public long openedAt() { return openedAt; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Confirm)) return false;
            Confirm that = (Confirm) o;
            return java.util.Objects.equals(title, that.title) && java.util.Objects.equals(lines, that.lines) && java.util.Objects.equals(onYes, that.onYes) && openedAt == that.openedAt;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { title, lines, onYes, openedAt });
        }

        @Override
        public String toString() {
            return "Confirm[" + "title=" + title + ", " + "lines=" + lines + ", " + "onYes=" + onYes + ", " + "openedAt=" + openedAt + "]";
        }
    }

    private static final long CONFIRM_DELAY_MILLIS = 5000L;
    private Confirm confirm;
    private final List<Button> confirmButtons = new ArrayList<>();

    private int confirmSecondsLeft() {
        if (confirm == null) {
            return 0;
        }
        long left = CONFIRM_DELAY_MILLIS - (System.currentTimeMillis() - confirm.openedAt());
        return left <= 0 ? 0 : (int) ((left + 999) / 1000);
    }

    private void openConfirm(String title, List<String> lines, Runnable onYes) {
        closeDropdown();
        confirm = new Confirm(title, lines, onYes, System.currentTimeMillis());
        rebuildAll();
    }

    private void closeConfirm() {
        confirm = null;
        rebuildAll();
    }

    private void buildConfirm() {
        Confirm c = confirm;
        int boxW = 340;
        int boxH = 26 + c.lines().size() * 11 + 14 + 34;
        int bx = (this.width - boxW) / 2;
        int by = (this.height - boxH) / 2;
        Renderable box = (graphics, mouseX, mouseY, partialTick) -> {
            graphics.fill(0, 0, this.width, this.height, ChatPanel.MODAL_DIM);
            HomeStyle.glass(graphics, bx, by - 2, boxW, boxH + 2);
            graphics.text(this.font, c.title(), bx + (boxW - this.font.width(c.title())) / 2, by + 9, HomeStyle.ACCENT, false);
            for (int i = 0; i < c.lines().size(); i++) {
                String line = c.lines().get(i);
                graphics.text(this.font, line, bx + (boxW - this.font.width(line)) / 2, by + 26 + i * 11, 0xFFB8B8B8, false);
            }
            for (int i = 0; i < confirmButtons.size(); i++) {
                Button button = confirmButtons.get(i);
                boolean hovered = button.active && mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                        && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight();
                int base = !button.active ? UI_ROW : i == 0 ? UI_DANGER : UI_BUTTON;
                fillRounded(graphics, button.getX(), button.getY(), button.getWidth(), button.getHeight(), hovered ? uiHover(base) : base);
                String label = button.getMessage().getString();
                graphics.text(this.font, label, button.getX() + (button.getWidth() - this.font.width(label)) / 2,
                        button.getY() + (button.getHeight() - 8) / 2, button.active ? 0xFFFFFFFF : UI_DISABLED, false);
            }
        };
        addRenderableOnly(box);
        int seconds = confirmSecondsLeft();
        Button yes = Button.builder(Component.literal(seconds > 0 ? "Yes (" + seconds + ")" : "Yes"), b -> {
            Runnable action = c.onYes();
            confirm = null;
            rebuildAll();
            action.run();
        }).bounds(bx + boxW / 2 - 104, by + boxH - 30, 100, 20).build();
        yes.active = seconds == 0;
        confirmButtons.clear();
        Button cancel = Button.builder(Component.literal("Cancel"), b -> closeConfirm())
                .bounds(bx + boxW / 2 + 4, by + boxH - 30, 100, 20).build();
        this.addWidget(yes);
        this.addWidget(cancel);
        confirmButtons.add(yes);
        confirmButtons.add(cancel);
    }

    private enum Section {FRIENDS, PARTY, CHATS}

    private static final class Header {
        private final String label;
        private final int y;
        private final Section section;

        public Header(String label, int y, Section section) {
            this.label = label;
            this.y = y;
            this.section = section;
        }

        public String label() { return label; }

        public int y() { return y; }

        public Section section() { return section; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Header)) return false;
            Header that = (Header) o;
            return java.util.Objects.equals(label, that.label) && y == that.y && java.util.Objects.equals(section, that.section);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { label, y, section });
        }

        @Override
        public String toString() {
            return "Header[" + "label=" + label + ", " + "y=" + y + ", " + "section=" + section + "]";
        }
    }

    private final List<Header> headers = new ArrayList<>();
    private int draggingBarId = -1;

    private void selectOther(UUID uuid, String name) {
        SocialService.get().reopenChat(uuid);
        openDirectChat(uuid, name);
        rebuildAll();
    }

    private void buildBlockedPage(SocialService service) {
        settingsTitle = "Blocked players";
        List<BlockedPlayer> blocked = service.blockedSnapshot();
        int visible = Math.max(1, Math.min(blocked.size(), settingsListVisible() - 1));
        List<BlockedPlayer> shown = searched(blocked, BlockedPlayer::name);
        boolean scrolls = shown.size() > visible;
        int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 2);
        settingsTitleY = y - 26;
        settingsNote = blocked.isEmpty() ? "You haven't blocked anyone." : "Blocked players can't send you anything.";
        settingsScroll = clampScroll(settingsScroll, shown.size(), visible);
        int x = (this.width - SETTINGS_WIDTH) / 2;
        addListSearch(y);
        y += SETTINGS_STEP;
        if (blocked.isEmpty()) {
            Button none = settingsButtonAt(x, y, SETTINGS_WIDTH, "Nobody is blocked", () -> { }, null);
            none.active = false;
            y += SETTINGS_STEP;
        }
        for (int i = settingsScroll; i < settingsScroll + visible && i < shown.size(); i++) {
            BlockedPlayer player = shown.get(i);
            settingsButtonAt(x, y, SETTINGS_WIDTH, "Unblock " + player.name(), () ->
                    service.unblockPlayer(player.uuid(), this::rebuildAll), null);
            y += SETTINGS_STEP;
        }
        if (scrolls) {
            y = addSettingsScroller(y, shown.size(), visible);
        }
        settingsButton(y, "Back", this::settingsBack);
    }

    private void buildReportPage(SocialService service) {
        settingsTitle = "Report " + reportName;
        int y = settingsTopNoted(4);
        settingsTitleY = y - 26;
        settingsNote = reportNote.isEmpty() ? "This goes to the official Hearth admins." : reportNote;
        int x = (this.width - SETTINGS_WIDTH) / 2;
        EditBox reasonBox = new EditBox(this.font, x, y, SETTINGS_WIDTH, 20, Component.literal("Reason"));
        reasonBox.setMaxLength(400);
        reasonBox.setHint(Component.literal("Type what happened..."));
        reasonBox.setValue(reportReasonText);
        reasonBox.setResponder(text -> reportReasonText = text);
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(reasonBox));
        addOurWidget(reasonBox);
        settingsBox = reasonBox;
        y += SETTINGS_STEP;
        settingsButton(y, "Include their recent messages: " + (reportIncludeChat ? "Yes" : "No"), () -> {
            reportIncludeChat = !reportIncludeChat;
            rebuildAll();
        });
        y += SETTINGS_STEP;
        settingsButton(y, "Send report", () -> {
            String reason = reportReasonText.trim();
            if (reason.isEmpty()) {
                reportNote = "Please type what happened first.";
                rebuildAll();
                return;
            }
            service.reportPlayer(reportUuid, reportName, reason, reportIncludeChat, () -> {
                settingsPage = SettingsPage.NONE;
                rebuildAll();
            }, message -> {
                reportNote = message;
                rebuildAll();
            });
        });
        y += SETTINGS_STEP;
        settingsButton(y, "Cancel", this::settingsBack);
    }

    private void buildGroupPages(SocialService service) {
        PartyInfo group = groupPageId == null ? null : service.groups().info(groupPageId);
        if (group == null) {
            settingsPage = SettingsPage.NONE;
            return;
        }
        int x = (this.width - SETTINGS_WIDTH) / 2;
        boolean iLead = isMe(group.leaderUuid());
        switch (settingsPage) {
            case GROUP: {
                settingsTitle = group.displayName();
                int y = settingsTop(4);
                settingsTitleY = y - 14;
                settingsButton(y, "Members (" + group.members().size() + ")...", () -> {
                    groupMembersResolved = new ArrayList<>();
                    service.resolveUsers(group.members(), members -> {
                        groupMembersResolved = members;
                        rebuildAll();
                    });
                    goToSettingsPage(SettingsPage.GROUP_MEMBERS);
                });
                y += SETTINGS_STEP;
                settingsButton(y, "Add a friend...", () -> goToSettingsPage(SettingsPage.GROUP_INVITE));
                y += SETTINGS_STEP;
                settingsButton(y, "Leave group...", () -> openConfirm("Leave " + group.displayName() + "?",
                        Compat.listOf("You'll stop getting its messages.", "Someone in it can invite you back."),
                        () -> service.leaveGroup(group.partyId(), () -> {
                            settingsPage = SettingsPage.NONE;
                            if (chatTarget == ChatTarget.GROUP) {
                                chatTarget = ChatTarget.NONE;
                            }
                            rebuildAll();
                        })));
                y += SETTINGS_STEP;
                settingsButton(y, "Done", () -> goToSettingsPage(SettingsPage.NONE));
            } break;
            case GROUP_MEMBERS: {
                settingsTitle = group.displayName() + " - members";
                List<UserRecord> members = new ArrayList<>();
                for (UserRecord member : groupMembersResolved) {
                    if (member != null) {
                        members.add(member);
                    }
                }
                int visible = Math.max(1, Math.min(members.size(), settingsListVisible()));
                boolean scrolls = members.size() > visible;
                int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 1);
                settingsTitleY = y - 26;
                settingsNote = members.isEmpty() ? "Loading members..." : (iLead ? "You lead this group." : "");
                settingsScroll = clampScroll(settingsScroll, members.size(), visible);
                int small = 58;
                for (int i = settingsScroll; i < settingsScroll + visible && i < members.size(); i++) {
                    UserRecord member = members.get(i);
                    boolean me = isMe(member.uuid());
                    boolean leader = member.uuid().equals(group.leaderUuid());
                    String label = member.username() + (leader ? " (leader)" : "") + (me ? " (you)" : "");
                    int labelWidth = SETTINGS_WIDTH - 2 * small - 8;
                    settingsLabels.add(new Object[]{x, y, label, labelWidth});
                    if (!me) {
                        if (iLead) {
                            settingsButtonAt(x + labelWidth + 4, y, small, "Leader", () -> openConfirm(
                                    "Make " + member.username() + " the leader?", Compat.listOf("You'll become an ordinary member."),
                                    () -> service.makeGroupLeader(group.partyId(), member.uuid(), () -> goToSettingsPage(SettingsPage.GROUP))), null);
                            settingsButtonAt(x + labelWidth + small + 8, y, small, "Remove", () ->
                                    service.kickFromGroup(group.partyId(), member.uuid(), () -> goToSettingsPage(SettingsPage.GROUP)), null);
                        } else {
                            settingsButtonAt(x + labelWidth + 4, y, small, blockLabel(member.uuid()), () -> askBlock(member.uuid(), member.username(), () -> { }), null);
                            settingsButtonAt(x + labelWidth + small + 8, y, small, "Report", () -> openReport(member.uuid(), member.username()), null);
                        }
                    }
                    y += SETTINGS_STEP;
                }
                if (members.isEmpty()) {
                    y += SETTINGS_STEP;
                }
                if (scrolls) {
                    y = addSettingsScroller(y, members.size(), visible);
                }
                settingsButton(y, "Back", this::settingsBack);
            } break;
            default: {
                settingsTitle = "Add a friend to " + group.displayName();
                List<UserRecord> candidates = new ArrayList<>();
                for (UserRecord friend : service.friendsSnapshot()) {
                    if (!group.members().contains(friend.uuid()) && !service.isBlocked(friend.uuid())) {
                        candidates.add(friend);
                    }
                }
                int visible = Math.max(1, Math.min(candidates.size(), settingsListVisible() - 1));
                List<UserRecord> shown = searched(candidates, UserRecord::username);
                boolean scrolls = shown.size() > visible;
                int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 2);
                settingsTitleY = y - 26;
                settingsNote = candidates.isEmpty() ? "None of your friends are left to add." : "They get an invite they can accept.";
                settingsScroll = clampScroll(settingsScroll, shown.size(), visible);
                addListSearch(y);
                y += SETTINGS_STEP;
                if (candidates.isEmpty()) {
                    Button none = settingsButtonAt(x, y, SETTINGS_WIDTH, "Nobody to add", () -> { }, null);
                    none.active = false;
                    y += SETTINGS_STEP;
                }
                for (int i = settingsScroll; i < settingsScroll + visible && i < shown.size(); i++) {
                    UserRecord friend = shown.get(i);
                    settingsButtonAt(x, y, SETTINGS_WIDTH, "Invite " + friend.username(), () ->
                            service.inviteFriendToGroup(group.partyId(), friend.uuid(), this::rebuildAll), null);
                    y += SETTINGS_STEP;
                }
                if (scrolls) {
                    y = addSettingsScroller(y, shown.size(), visible);
                }
                settingsButton(y, "Back", this::settingsBack);
            } break;
        }
    }

    private enum SidebarMode {HOME, PARTY, GROUP}

    private SidebarMode sidebarMode = SidebarMode.HOME;
    private String sidebarGroupId;
    private boolean friendsOpen = true;
    private boolean staticSidebar;
    private final List<Painter> staticPainters = new ArrayList<>();
    private int friendsTab;
    private boolean friendsOnlineOnly;
    private int railScroll;
    private int panelScroll;
    private int friendsScroll;
    private List<UserRecord> panelMembers = new ArrayList<>();
    private int memberRefreshCountdown;
    private EditBox sidebarSearch;
    private EditBox addFriendBox;
    private String sidebarSearchDraft = "";
    private String addFriendDraft = "";
    private String friendsNote = "";

    private static final class Rect {
        private final int x;
        private final int y;
        private final int w;
        private final int h;

        public Rect(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public int x() { return x; }

        public int y() { return y; }

        public int w() { return w; }

        public int h() { return h; }

        boolean has(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Rect)) return false;
            Rect that = (Rect) o;
            return x == that.x && y == that.y && w == that.w && h == that.h;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { x, y, w, h });
        }

        @Override
        public String toString() {
            return "Rect[" + "x=" + x + ", " + "y=" + y + ", " + "w=" + w + ", " + "h=" + h + "]";
        }
    }

    private interface Painter {
        void paint(GuiGraphicsExtractor g, int mouseX, int mouseY);
    }

    private static final class Zone {
        private final Rect rect;
        private final Rect gate;
        private final Runnable action;
        private final Runnable rightAction;

        public Zone(Rect rect, Rect gate, Runnable action, Runnable rightAction) {
            this.rect = rect;
            this.gate = gate;
            this.action = action;
            this.rightAction = rightAction;
        }

        public Rect rect() { return rect; }

        public Rect gate() { return gate; }

        public Runnable action() { return action; }

        public Runnable rightAction() { return rightAction; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Zone)) return false;
            Zone that = (Zone) o;
            return java.util.Objects.equals(rect, that.rect) && java.util.Objects.equals(gate, that.gate) && java.util.Objects.equals(action, that.action) && java.util.Objects.equals(rightAction, that.rightAction);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { rect, gate, action, rightAction });
        }

        @Override
        public String toString() {
            return "Zone[" + "rect=" + rect + ", " + "gate=" + gate + ", " + "action=" + action + ", " + "rightAction=" + rightAction + "]";
        }
    }

    private static final class MenuItem {
        private final String label;
        private final boolean enabled;
        private final Runnable action;
        private final Runnable rightAction;

        public MenuItem(String label, boolean enabled, Runnable action, Runnable rightAction) {
            this.label = label;
            this.enabled = enabled;
            this.action = action;
            this.rightAction = rightAction;
        }

        public String label() { return label; }

        public boolean enabled() { return enabled; }

        public Runnable action() { return action; }

        public Runnable rightAction() { return rightAction; }

        MenuItem(String label, boolean enabled, Runnable action) {
            this(label, enabled, action, null);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MenuItem)) return false;
            MenuItem that = (MenuItem) o;
            return java.util.Objects.equals(label, that.label) && enabled == that.enabled && java.util.Objects.equals(action, that.action) && java.util.Objects.equals(rightAction, that.rightAction);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { label, enabled, action, rightAction });
        }

        @Override
        public String toString() {
            return "MenuItem[" + "label=" + label + ", " + "enabled=" + enabled + ", " + "action=" + action + ", " + "rightAction=" + rightAction + "]";
        }
    }

    private final List<Painter> backPainters = new ArrayList<>();
    private final List<Painter> frontPainters = new ArrayList<>();
    private final List<Zone> zones = new ArrayList<>();
    private String hoverTooltip;

    private String menuTitle = "";
    private String menuNote = "";
    private java.util.function.Supplier<List<MenuItem>> menuSupplier;
    private List<MenuItem> pickItems = new ArrayList<>();
    private final java.util.Set<UUID> newGroupPicks = new java.util.HashSet<>();
    private String newGroupName = "";
    private String lookPartyId;
    private String lookIcon = "";
    private String lookName = "";
    private int lookColor;
    private boolean lookIsGroup;
    private boolean lookCanRename;

    private static final int[] BADGE_COLORS = {0xFF5865F2, 0xFF3BA55D, 0xFFED4245, 0xFFFAA61A, 0xFFEB459E, 0xFF1ABC9C,
            0xFF9B59B6, 0xFFE67E22, 0xFF2980B9, 0xFFE91E63, 0xFF607D8B, 0xFF8D6E63, 0xFF009688, 0xFFB71C1C, 0xFF6A1B9A, 0xFF37474F};
    private static final int SB_ROW = 24;
    private static final int RAIL_STEP = 31;
    private static final int RAIL_ICON = 25;
    private static final int RAIL_WIDTH = 34;

    private int sidebarW() {
        return Math.max(230, Math.min(290, this.width * 3 / 10));
    }

    private int barH() {
        return 36;
    }

    private int panelX() {
        return RAIL_WIDTH + 2;
    }

    private int panelW() {
        return sidebarW() - panelX();
    }

    private String partyTitle(PartyInfo party) {
        if (party.isGroup()) {
            return party.displayName();
        }
        return SocialService.get().displayNameOf(party.leaderUuid()) + "'s Guild";
    }

    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && this.font.width(cut + "...") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    private static int lighten(int color) {
        int r = Math.min(255, ((color >> 16) & 0xFF) + 28);
        int g = Math.min(255, ((color >> 8) & 0xFF) + 28);
        int b = Math.min(255, (color & 0xFF) + 28);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void fillRounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int r = Math.min(3, Math.min(w, h) / 2);
        g.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = r - i;
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
    }

    private void frameRounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int r = Math.min(3, Math.min(w, h) / 2);
        int outerR = r + 1;
        int outerH = h + 2;
        int middleFrom = y + r;
        int middleTo = y + h - r;
        g.fill(x - 1, middleFrom, x, middleTo, color);
        g.fill(x + w, middleFrom, x + w + 1, middleTo, color);
        for (int row = y - 1; row < middleFrom; row++) {
            int t = row - (y - 1);
            int outerInset = outerR - t;
            int u = row - y;
            int innerInset = u >= 0 ? r - u : -1;
            ringRow(g, x, w, row, outerInset, innerInset, color);
            int mirror = y + h - 1 - (row - y);
            ringRow(g, x, w, mirror, outerInset, innerInset, color);
        }
    }

    private void ringRow(GuiGraphicsExtractor g, int x, int w, int row, int outerInset, int innerInset, int color) {
        int outerLeft = x - 1 + Math.max(0, outerInset);
        int outerRight = x + w + 1 - Math.max(0, outerInset);
        if (innerInset < 0) {
            g.fill(outerLeft, row, outerRight, row + 1, color);
            return;
        }
        int innerLeft = x + Math.max(0, innerInset);
        int innerRight = x + w - Math.max(0, innerInset);
        g.fill(outerLeft, row, innerLeft, row + 1, color);
        g.fill(innerRight, row, outerRight, row + 1, color);
    }

    private void drawArt(GuiGraphicsExtractor g, int x, int y, String[] rows, Map<Character, Integer> palette, int scale) {
        for (int row = 0; row < rows.length; row++) {
            for (int col = 0; col < rows[row].length(); col++) {
                Integer color = palette.get(rows[row].charAt(col));
                if (color != null) {
                    g.fill(x + col * scale, y + row * scale, x + (col + 1) * scale, y + (row + 1) * scale, color);
                }
            }
        }
    }

    private static int whiten(int color, float amount) {
        int a = (color >>> 24) & 0xFF;
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        r += (int) ((255 - r) * amount);
        g += (int) ((255 - g) * amount);
        b += (int) ((255 - b) * amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void drawArtFit(GuiGraphicsExtractor g, int x, int y, String[] rows, Map<Character, Integer> palette, int size, float lit) {
        int srcH = rows.length;
        int srcW = rows[0].length();
        for (int dy = 0; dy < size; dy++) {
            float y0 = dy * (float) srcH / size;
            float y1 = (dy + 1) * (float) srcH / size;
            for (int dx = 0; dx < size; dx++) {
                float x0 = dx * (float) srcW / size;
                float x1 = (dx + 1) * (float) srcW / size;
                float weight = 0;
                float alpha = 0;
                float r = 0;
                float gr = 0;
                float b = 0;
                for (int sy = (int) Math.floor(y0); sy < Math.min(srcH, (int) Math.ceil(y1)); sy++) {
                    float wy = Math.min(y1, sy + 1) - Math.max(y0, sy);
                    for (int sx = (int) Math.floor(x0); sx < Math.min(srcW, (int) Math.ceil(x1)); sx++) {
                        float wx = Math.min(x1, sx + 1) - Math.max(x0, sx);
                        float cover = wx * wy;
                        weight += cover;
                        Integer color = palette.get(rows[sy].charAt(sx));
                        if (color != null) {
                            alpha += cover;
                            r += cover * ((color >> 16) & 0xFF);
                            gr += cover * ((color >> 8) & 0xFF);
                            b += cover * (color & 0xFF);
                        }
                    }
                }
                if (alpha <= 0 || alpha / weight < 0.35f) {
                    continue;
                }
                int color = 0xFF000000 | (Math.round(r / alpha) << 16) | (Math.round(gr / alpha) << 8) | Math.round(b / alpha);
                g.fill(x + dx, y + dy, x + dx + 1, y + dy + 1, lit > 0 ? whiten(color, lit) : color);
            }
        }
    }

    private void drawArtLit(GuiGraphicsExtractor g, int x, int y, String[] rows, Map<Character, Integer> palette, int scale, float lit) {
        for (int row = 0; row < rows.length; row++) {
            for (int col = 0; col < rows[row].length(); col++) {
                Integer color = palette.get(rows[row].charAt(col));
                if (color != null) {
                    g.fill(x + col * scale, y + row * scale, x + (col + 1) * scale, y + (row + 1) * scale, lit > 0 ? whiten(color, lit) : color);
                }
            }
        }
    }

    private static Map<Character, Integer> palette(Object... pairs) {
        Map<Character, Integer> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Character) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    private static final String[] DM_ART = {
            "...aaaaaaaaaaaaaaaaaaa...",
            "..aaaaaaaaaaaaaaaaaaaaa..",
            ".aaaaaaaaaaaaaaaaaaaaaaa.",
            "aaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaabbbbbbbbbbbbbbbaaaaa",
            "aaaabbbbbbbbbbbbbbbbbaaaa",
            "aaaabbbbbbbbcbbbbbbbbaaaa",
            "aaaabbbbbbbccbbbbbbbbaaaa",
            "aaaabbbbbbbcdcbbbbbbbaaaa",
            "aaaabbbbbbccdccbbbbbbaaaa",
            "aaaabbbbbbcdddcbbbbbbaaaa",
            "aaaabbbbbbcdddcbbbbbbaaaa",
            "aaaabbbbbbbcccbbbbbbbaaaa",
            "aaaabbbbbbbbbbbbbbbbbaaaa",
            "aaaaabbbbbbbbbbbbbbbaaaaa",
            "aaaaaaabbbbbaaaaaaaaaaaaa",
            "aaaaaaaabbbaaaaaaaaaaaaaa",
            "aaaaaaaabaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaa",
            ".aaaaaaaaaaaaaaaaaaaaaaa.",
            "..aaaaaaaaaaaaaaaaaaaaa..",
            "...aaaaaaaaaaaaaaaaaaa..."};
    private static final Map<Character, Integer> DM_PALETTE = palette('b', 0xFFFFFFFF, 'c', 0xFFFF8A1F, 'd', 0xFFFFD23F);
    private static final String[] STEVE_ART = {
            "....a....",
            "...abc...",
            "...adc...",
            ".aaaeaaa.",
            "abbdbdedc",
            ".ccececc.",
            "..abcbc..",
            "..adadc..",
            "..ababc..",
            ".aeebdec.",
            "..adcdc..",
            "..aecbc..",
            "..abadc..",
            ".aadaeca.",
            "affgfhfhc",
            ".ccccccc."};
    private static final Map<Character, Integer> STEVE_PALETTE = palette('a', 0xFF3C3C3C, 'b', 0xFF868686, 'c', 0xFF323232, 'd', 0xFF959595, 'e', 0xFF787878, 'f', 0xFFA8A8A8, 'g', 0xFF9D9D9D, 'h', 0xFFB0B0B0);
    private static final String[] GEAR_ART = {
            "..WWW........",
            "WWWsWWWWWWWW.",
            ".sWWWssssssss",
            "...sss.......",
            ".............",
            "......WWW....",
            "WWWWWWWsWWWW.",
            ".sssssWWWssss",
            ".......sss...",
            ".............",
            "..WWW........",
            "WWWsWWWWWWWW.",
            ".sWWWssssssss",
            "...sss......."};
    private static final Map<Character, Integer> GEAR_PALETTE = palette('W', 0xFFA8A8A8, 's', 0xFF3F3F3F);
    private static final String[] PAINTING_ART = {
            "......a......",
            ".....abb.....",
            "....bb.cb....",
            "deefeeffffffg",
            "ehiiiiiiiiihg",
            "eiijkkkkkjiig",
            "fijkkkkkkkjig",
            "fikkkkkkkkkig",
            "fikkkkkkkkkie",
            "fijkkkkkkkjif",
            "fiijkkkkkjiie",
            "fhiiiiiiiiihe",
            "gggffeefeeedf",
            "lllllllllllll"};
    private static final Map<Character, Integer> PAINTING_PALETTE = palette('a', 0xFF626262, 'b', 0xFF343434, 'c', 0xFF262626, 'd', 0xFF9C9C9C, 'e', 0xFF767676, 'f', 0xFF4D4D4D, 'g', 0xFF434343, 'h', 0xFF8A8A8A, 'i', 0xFF959595, 'j', 0xFFACACAC, 'k', 0xFFC3C3C3, 'l', 0xFF1D1D1D);

    private static java.lang.reflect.Method poseMethod;
    private static java.lang.reflect.Method pushMethod;
    private static java.lang.reflect.Method popMethod;
    private static java.lang.reflect.Method translateMethod;
    private static java.lang.reflect.Method scaleMethod;
    private static boolean poseLooked;

    private static boolean lookUpPose(GuiGraphicsExtractor g) {
        if (!poseLooked) {
            poseLooked = true;
            try {
                poseMethod = g.getClass().getMethod("pose");
                Object pose = poseMethod.invoke(g);
                pushMethod = pose.getClass().getMethod("pushMatrix");
                popMethod = pose.getClass().getMethod("popMatrix");
                translateMethod = pose.getClass().getMethod("translate", float.class, float.class);
                scaleMethod = pose.getClass().getMethod("scale", float.class, float.class);
            } catch (ReflectiveOperationException | RuntimeException e) {
                poseMethod = null;
            }
        }
        return poseMethod != null;
    }

    private void drawBadgeText(GuiGraphicsExtractor g, String text, int x, int y, int w, int h, int color) {
        int glyphWidth = this.font.width(text) - 1;
        float scale = Math.min(1.0f, (w - 4) / (float) Math.max(1, glyphWidth));
        float cx = x + w / 2.0f;
        float cy = y + h / 2.0f;
        if (scale < 1.0f && !lookUpPose(g)) {
            String shown = fit(text, w - 2);
            g.text(this.font, shown, x + (w - (this.font.width(shown) - 1)) / 2, y + (h - 7) / 2, color, false);
            return;
        }
        if (scale >= 1.0f) {
            g.text(this.font, text, Math.round(cx - glyphWidth / 2.0f), Math.round(cy - 3.5f), color, false);
            return;
        }
        try {
            Object pose = poseMethod.invoke(g);
            pushMethod.invoke(pose);
            translateMethod.invoke(pose, cx, cy);
            scaleMethod.invoke(pose, scale, scale);
            g.text(this.font, text, Math.round(-glyphWidth / 2.0f), -4, color, false);
            popMethod.invoke(pose);
        } catch (ReflectiveOperationException | RuntimeException e) {
            String shown = fit(text, w - 2);
            g.text(this.font, shown, x + (w - (this.font.width(shown) - 1)) / 2, y + (h - 7) / 2, color, false);
        }
    }

    private void drawPixels(GuiGraphicsExtractor g, int x, int y, String[] pattern, int color) {
        for (int row = 0; row < pattern.length; row++) {
            for (int col = 0; col < pattern[row].length(); col++) {
                if (pattern[row].charAt(col) == '#') {
                    g.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }

    private static final String[] CROSS = {"#...#", ".#.#.", "..#..", ".#.#.", "#...#"};
    private void zone(Rect rect, Rect gate, Runnable action) {
        zones.add(new Zone(rect, gate, action, null));
    }

    private void zone(Rect rect, Rect gate, Runnable action, Runnable rightAction) {
        zones.add(new Zone(rect, gate, action, rightAction));
    }

    private void drawButtonBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int base, boolean hovered) {
        fillRounded(g, x, y, w, h, hovered ? lighten(lighten(base)) : base);
    }

    private void textButton(int x, int y, int w, int h, String label, Runnable action) {
        Rect rect = new Rect(x, y, w, h);
        frontPainters.add((g, mx, my) -> {
            boolean hovered = rect.has(mx, my);
            drawButtonBox(g, x, y, w, h, 0xFF40444B, hovered);
            g.text(this.font, label, x + (w - this.font.width(label)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, true);
        });
        zone(rect, null, action);
    }

    private void buildSidebar() {
        backPainters.clear();
        frontPainters.clear();
        zones.clear();
        int sw = sidebarW();
        int barTop = this.height - barH();
        backPainters.add((g, mx, my) -> {
            g.fill(0, 0, RAIL_WIDTH, barTop, 0x99101014);
            g.fill(RAIL_WIDTH, 0, sw, barTop, 0x77000000);
            g.fill(0, barTop, sw, this.height, 0xCC0B0B0E);
        });
        buildRail(barTop);
        if (friendsOpen) {
            buildHomePanel(barTop);
            buildFriendsPanel();
        } else if (sidebarMode == SidebarMode.PARTY && SocialService.get().currentParty() != null) {
            buildMemberPanel(barTop, SocialService.get().currentParty());
        } else if (sidebarMode == SidebarMode.GROUP && sidebarGroupId != null
                && SocialService.get().groups().info(sidebarGroupId) != null) {
            buildMemberPanel(barTop, SocialService.get().groups().info(sidebarGroupId));
        } else {
            sidebarMode = SidebarMode.HOME;
            buildHomePanel(barTop);
        }
        buildBottomBar(barTop);
    }

    private static final class RailItem {
        private final String letters;
        private final int color;
        private final boolean selected;
        private final int unread;
        private final String tooltip;
        private final Runnable click;

        public RailItem(String letters, int color, boolean selected, int unread, String tooltip, Runnable click) {
            this.letters = letters;
            this.color = color;
            this.selected = selected;
            this.unread = unread;
            this.tooltip = tooltip;
            this.click = click;
        }

        public String letters() { return letters; }

        public int color() { return color; }

        public boolean selected() { return selected; }

        public int unread() { return unread; }

        public String tooltip() { return tooltip; }

        public Runnable click() { return click; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RailItem)) return false;
            RailItem that = (RailItem) o;
            return java.util.Objects.equals(letters, that.letters) && color == that.color && selected == that.selected && unread == that.unread && java.util.Objects.equals(tooltip, that.tooltip) && java.util.Objects.equals(click, that.click);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { letters, color, selected, unread, tooltip, click });
        }

        @Override
        public String toString() {
            return "RailItem[" + "letters=" + letters + ", " + "color=" + color + ", " + "selected=" + selected + ", " + "unread=" + unread + ", " + "tooltip=" + tooltip + ", " + "click=" + click + "]";
        }
    }

    private void buildRail(int barTop) {
        SocialService service = SocialService.get();
        PartyInfo party = service.currentParty();
        List<RailItem> fixed = new ArrayList<>();
        fixed.add(new RailItem("@dm", 0xFF2B2D31, sidebarMode == SidebarMode.HOME, service.totalUnreadDirectCount(),
                "Direct messages", () -> {
                    sidebarMode = SidebarMode.HOME;
                    panelScroll = 0;
                    rebuildAll();
                }));
        if (party != null) {
            fixed.add(new RailItem(party.badge(partyTitle(party)), BADGE_COLORS[Math.floorMod(party.color(), 16)],
                    sidebarMode == SidebarMode.PARTY, service.unreadPartyCount(), partyTitle(party), () -> openPartySidebar()));
        } else {
            fixed.add(new RailItem("G", 0xFF2B2D31, false, 0, "Create a Guild", () -> service.createParty(this::openPartySidebar)));
        }
        List<RailItem> scrolling = new ArrayList<>();
        for (GroupChats.GroupView group : service.groups().groups()) {
            PartyInfo info = group.info();
            scrolling.add(new RailItem(info.badge(info.displayName()), BADGE_COLORS[Math.floorMod(info.color(), 16)],
                    sidebarMode == SidebarMode.GROUP && info.partyId().equals(sidebarGroupId), group.unread(),
                    info.displayName(), () -> openGroupSidebar(info.partyId())));
        }
        scrolling.add(new RailItem("+", 0xFF2B2D31, false, 0, "New group chat", this::openNewGroupModal));

        int top = 8;
        int y = top;
        for (RailItem item : fixed) {
            addRailItem(item, 4, y);
            y += RAIL_STEP;
        }
        int dividerY = y - 4;
        backPainters.add((g, mx, my) -> g.fill(8, dividerY, RAIL_WIDTH - 6, dividerY + 1, 0xFF4F545C));
        int visible = Math.max(1, (barTop - 6 - y) / RAIL_STEP);
        railScroll = Math.max(0, Math.min(railScroll, Math.max(0, scrolling.size() - visible)));
        for (int i = railScroll; i < Math.min(scrolling.size(), railScroll + visible); i++) {
            addRailItem(scrolling.get(i), 4, y);
            y += RAIL_STEP;
        }
    }

    private void addRailItem(RailItem item, int x, int y) {
        Rect rect = new Rect(x, y, RAIL_ICON, RAIL_ICON);
        frontPainters.add((g, mx, my) -> {
            boolean hovered = rect.has(mx, my);
            if (item.selected()) {
                g.fill(0, y + 6, 2, y + RAIL_ICON - 6, 0xFFFFFFFF);
            }
            fillRounded(g, x, y, RAIL_ICON, RAIL_ICON, hovered || item.selected() ? lighten(item.color()) : item.color());
            if (item.letters().equals("@dm")) {
                drawArt(g, x, y, DM_ART, DM_PALETTE, 1);
            } else if (item.letters().equals("+")) {
                int cx = x + RAIL_ICON / 2;
                int cy = y + RAIL_ICON / 2;
                g.fill(cx - 3, cy, cx + 4, cy + 1, 0xFFFFFFFF);
                g.fill(cx, cy - 3, cx + 1, cy + 4, 0xFFFFFFFF);
            } else {
                drawBadgeText(g, item.letters(), x, y, RAIL_ICON, RAIL_ICON, 0xFFFFFFFF);
            }
            if (item.unread() > 0) {
                String count = item.unread() > 9 ? "9+" : String.valueOf(item.unread());
                int bw = this.font.width(count) + 4;
                g.fill(x + RAIL_ICON - bw + 3, y + RAIL_ICON - 10, x + RAIL_ICON + 3, y + RAIL_ICON + 2, 0xFFED4245);
                g.text(this.font, count, x + RAIL_ICON - bw + 5, y + RAIL_ICON - 8, 0xFFFFFFFF, false);
            }
            if (hovered) {
                hoverTooltip = item.tooltip();
            }
        });
        zone(rect, null, item.click());
    }

    private void openPartySidebar() {
        sidebarMode = SidebarMode.PARTY;
        friendsOpen = false;
        panelScroll = 0;
        chatTarget = ChatTarget.PARTY;
        chatScroll = 0;
        lastKnownTranscriptSize = -1;
        refreshPanelMembers(true);
        rebuildAll();
    }

    private void openGroupSidebar(String groupId) {
        sidebarMode = SidebarMode.GROUP;
        sidebarGroupId = groupId;
        friendsOpen = false;
        panelScroll = 0;
        chatTarget = ChatTarget.GROUP;
        chatGroupId = groupId;
        chatScroll = 0;
        lastKnownTranscriptSize = -1;
        refreshPanelMembers(true);
        rebuildAll();
    }

    private void refreshPanelMembers(boolean now) {
        if (friendsOpen || sidebarMode == SidebarMode.HOME) {
            return;
        }
        if (!now && ++memberRefreshCountdown < 5) {
            return;
        }
        memberRefreshCountdown = 0;
        SocialService service = SocialService.get();
        PartyInfo info = sidebarMode == SidebarMode.PARTY ? service.currentParty()
                : (sidebarGroupId == null ? null : service.groups().info(sidebarGroupId));
        if (info == null) {
            return;
        }
        service.resolveUsersQuietly(new ArrayList<>(info.members()), members -> {
            List<UserRecord> clean = new ArrayList<>();
            for (UserRecord member : members) {
                if (member != null) {
                    clean.add(member);
                }
            }
            boolean changed = clean.size() != panelMembers.size();
            if (!changed) {
                for (int i = 0; i < clean.size(); i++) {
                    if (!clean.get(i).equals(panelMembers.get(i))) {
                        changed = true;
                        break;
                    }
                }
            }
            panelMembers = clean;
            if (changed && settingsPage == SettingsPage.NONE) {
                rebuildAll();
            }
        }, () -> { });
    }

    private void buildHomePanel(int barTop) {
        SocialService service = SocialService.get();
        int x = panelX() + 6;
        int w = panelW() - 12;
        if (staticSidebar) {
            String shown = sidebarSearchDraft.isEmpty() ? "Find or start a conversation" : sidebarSearchDraft;
            int shade = sidebarSearchDraft.isEmpty() ? 0xFF8A8D91 : 0xFFFFFFFF;
            frontPainters.add((g, mx, my) -> {
                g.fill(x, 8, x + w, 26, 0xFF000000);
                g.fill(x + 1, 9, x + w - 1, 25, 0xFF1E1F22);
                g.text(this.font, fit(shown, w - 10), x + 5, 13, shade, false);
            });
        } else {
            sidebarSearch = new EditBox(this.font, x, 8, w, 18, Component.literal("Find or start a conversation"));
            sidebarSearch.setMaxLength(32);
            sidebarSearch.setHint(Component.literal("Find or start a conversation"));
            sidebarSearch.setValue(sidebarSearchDraft);
            sidebarSearch.setResponder(text -> {
                if (!text.equals(sidebarSearchDraft)) {
                    sidebarSearchDraft = text;
                    panelScroll = 0;
                    rebuildAll();
                }
            });
            addRenderableOnly(caldoris.hearth.client.HomeStyle.field(sidebarSearch));
            addOurWidget(sidebarSearch);
        }

        int y = 32;
        Rect friendsRect = new Rect(x, y, w, 24);
        int pending = service.incomingRequestsSnapshot().size();
        frontPainters.add((g, mx, my) -> {
            boolean hovered = friendsRect.has(mx, my);
            drawButtonBox(g, friendsRect.x(), friendsRect.y(), friendsRect.w(), 24, friendsOpen ? 0xFF474B54 : 0xFF3A3D45, hovered);
            g.text(this.font, "Friends", friendsRect.x() + 10, friendsRect.y() + 8, 0xFFFFFFFF, true);
            if (pending > 0) {
                String count = String.valueOf(pending);
                int bw = this.font.width(count) + 6;
                g.fill(friendsRect.x() + friendsRect.w() - bw - 6, friendsRect.y() + 6, friendsRect.x() + friendsRect.w() - 6, friendsRect.y() + 18, 0xFFED4245);
                g.text(this.font, count, friendsRect.x() + friendsRect.w() - bw - 3, friendsRect.y() + 8, 0xFFFFFFFF, false);
            }
        });
        zone(friendsRect, null, () -> {
            friendsOpen = true;
            friendsTab = 0;
            friendsScroll = 0;
            chatTarget = ChatTarget.NONE;
            rebuildAll();
        });
        y += 30;
        backPainters.add((g, mx, my) -> g.text(this.font, "Direct Messages", x + 2, 62, 0xFFA3A6AA, false));
        if (!staticSidebar && service.totalUnreadCount() > 0) {
            textButton(x + w - 80, 57, 80, 15, "Mark as read", service::markAllRead);
        }
        y = 74;

        List<SocialService.ChatEntry> chats = new ArrayList<>();
        String filter = sidebarSearchDraft.trim().toLowerCase(java.util.Locale.ROOT);
        for (SocialService.ChatEntry chat : service.allChats()) {
            if (filter.isEmpty() || chat.name().toLowerCase(java.util.Locale.ROOT).contains(filter)) {
                chats.add(chat);
            }
        }
        Map<UUID, UserRecord> friendsByUuid = new HashMap<>();
        for (UserRecord friend : service.friendsSnapshot()) {
            friendsByUuid.put(friend.uuid(), friend);
        }
        Map<UUID, Integer> inviteCounts = new HashMap<>();
        for (PartyInvite invite : service.incomingPartyInvitesSnapshot()) {
            inviteCounts.merge(invite.fromUuid(), 1, Integer::sum);
            boolean listed = false;
            for (SocialService.ChatEntry chat : chats) {
                if (chat.uuid().equals(invite.fromUuid())) {
                    listed = true;
                }
            }
            if (!listed && filter.isEmpty()) {
                chats.add(new SocialService.ChatEntry(invite.fromUuid(), invite.fromUsername(), friendsByUuid.containsKey(invite.fromUuid())));
            }
        }
        chats.sort((a, b) -> Integer.compare(inviteCounts.getOrDefault(b.uuid(), 0) > 0 ? 1 : 0, inviteCounts.getOrDefault(a.uuid(), 0) > 0 ? 1 : 0));
        int visible = Math.max(1, (barTop - 4 - y) / SB_ROW);
        panelScroll = Math.max(0, Math.min(panelScroll, Math.max(0, chats.size() - visible)));
        for (int i = panelScroll; i < Math.min(chats.size(), panelScroll + visible); i++) {
            SocialService.ChatEntry chat = chats.get(i);
            UserRecord record = chat.friend() ? friendsByUuid.get(chat.uuid()) : service.otherChatRecord(chat.uuid());
            boolean open = chatTarget == ChatTarget.DIRECT && chat.uuid().equals(chatFriendUuid);
            addPersonRow(x, y, w, chat.uuid(), chat.name(), record, false, false, open,
                    service.unreadDirectCount(chat.uuid()) + inviteCounts.getOrDefault(chat.uuid(), 0),
                    true, () -> {
                        if (chatTarget == ChatTarget.DIRECT && chat.uuid().equals(chatFriendUuid)) {
                            friendsOpen = true;
                            chatTarget = ChatTarget.NONE;
                            rebuildAll();
                        } else {
                            selectOther(chat.uuid(), chat.name());
                        }
                    }, PersonContext.DM);
            y += SB_ROW;
        }
    }

    private enum PersonContext {DM, FRIEND, PARTY, GROUP}

    private static final float NAME_SCALE = 0.9F;
    private static final float NOTE_SCALE = 0.7F;
    private static final int NOTE_GREEN = 0xFF4CD27A;
    private static final int NOTE_GRAY = 0xFF8E9297;

    private static String lowerFirst(String text) {
        return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }

    private static void drawMuted(GuiGraphicsExtractor g, int x, int y) {
        int color = 0xFF9AA0A8;
        g.fill(x + 4, y, x + 5, y + 1, color);
        g.fill(x + 3, y + 1, x + 6, y + 2, color);
        g.fill(x + 2, y + 2, x + 7, y + 6, color);
        g.fill(x + 1, y + 6, x + 8, y + 7, color);
        g.fill(x + 4, y + 8, x + 5, y + 9, color);
        for (int i = 0; i < 9; i++) {
            g.fill(x + i, y + i, x + i + 2, y + i + 1, 0xFFED4245);
        }
    }

    private void addPersonRow(int x, int y, int w, UUID uuid, String name, UserRecord record, boolean leader, boolean admin,
                              boolean selected, int unread, boolean closable, Runnable onClick, PersonContext context) {
        Rect row = new Rect(x, y, w, SB_ROW - 2);
        Presence presence = record == null ? Presence.OFFLINE
                : record.effectivePresence(SocialService.get().serverNowMillis(), SocialService.PRESENCE_STALE_AFTER_MILLIS);
        PlayerHeadIcon head = new PlayerHeadIcon(x + 4, y + 3, uuid, name, presence, leader, record != null).withAdmin(admin);
        int gearX = x + w - 18;
        int closeX = x + w - 36;
        Rect gearRect = new Rect(gearX, y + 3, 16, SB_ROW - 8);
        Rect closeRect = new Rect(closeX, y + 3, 16, SB_ROW - 8);
        frontPainters.add((g, mx, my) -> {
            boolean hovered = row.has(mx, my);
            if (hovered || selected) {
                fillRounded(g, row.x(), row.y(), row.w(), row.h(), selected && !hovered ? 0x33FFFFFF : 0x44FFFFFF);
            }
            head.extractRenderState(g, mx, my, 0f);
            int textRight = hovered ? (closable ? closeX : gearX) - 2 : x + w - 4;
            boolean muted = context != PersonContext.PARTY && context != PersonContext.GROUP && SocialService.get().isMuted("D:" + uuid);
            if (unread > 0 && !hovered) {
                String count = unread > 9 ? "9+" : String.valueOf(unread);
                int bw = this.font.width(count) + 6;
                g.fill(x + w - bw - 4, y + 5, x + w - 4, y + 17, muted ? 0xFF5C636B : 0xFFED4245);
                g.text(this.font, count, x + w - bw - 1, y + 7, 0xFFFFFFFF, false);
                textRight = x + w - bw - 8;
            }
            if (muted && !hovered) {
                drawMuted(g, textRight - 9, y + 8);
                textRight -= 13;
            }
            int nameColor = presence == Presence.OFFLINE ? 0xFFB5B8BC : 0xFFFFFFFF;
            SocialService.PresenceNote note = record != null && (context == PersonContext.PARTY || context == PersonContext.GROUP)
                    ? SocialService.get().presenceNote(record) : null;
            if (note == null) {
                g.text(this.font, fit(name, textRight - (x + 26)), x + 26, y + 7, nameColor, true);
            } else {
                TextTools.drawScaled(g, this.font, TextTools.fitScaled(this.font, name, NAME_SCALE, textRight - (x + 26)), x + 26, y + 4, nameColor, NAME_SCALE, true);
                TextTools.drawScaled(g, this.font, TextTools.fitScaled(this.font, note.text(), NOTE_SCALE, textRight - (x + 26)), x + 26, y + 13,
                        note.playing() ? NOTE_GREEN : NOTE_GRAY, NOTE_SCALE, false);
            }
            if (hovered) {
                drawArtLit(g, gearX + 1, y + 5, GEAR_ART, GEAR_PALETTE, 1, gearRect.has(mx, my) ? 0.28f : 0f);
                if (closable) {
                    drawPixels(g, closeX + 5, y + 8, CROSS, closeRect.has(mx, my) ? 0xFFFF6B6B : 0xFFB5B8BC);
                }
            }
        });
        zone(row, null, onClick, () -> openPersonMenu(uuid, name, context));
        zone(gearRect, row, () -> openPersonMenu(uuid, name, context));
        if (closable) {
            zone(closeRect, row, () -> {
                SocialService.get().closeChat(uuid);
                if (chatTarget == ChatTarget.DIRECT && uuid.equals(chatFriendUuid)) {
                    chatTarget = ChatTarget.NONE;
                }
                rebuildAll();
            });
        }
    }

    private void buildMemberPanel(int barTop, PartyInfo info) {
        SocialService service = SocialService.get();
        UUID me = PlayerIdentity.localUuid();
        int x = panelX() + 6;
        int w = panelW() - 12;
        String title = partyTitle(info);
        backPainters.add((g, mx, my) -> g.text(this.font, fit(title, w - 4), x + 2, 12, 0xFFFFFFFF, true));
        int y = 28;
        boolean isParty = !info.isGroup();
        addPanelButton(x, y, w, isParty ? "Guild Settings" : "Group Settings", () -> {
            if (isParty) {
                openPartySettings();
            } else {
                openGroupSettings(info.partyId());
            }
        });
        y += 26;
        if (info.canInvite(me)) {
            addPanelButton(x, y, w, "Invite a friend", () -> openInvitePick(info));
            y += 26;
        }
        List<UserRecord> members = panelMembers.isEmpty() ? new ArrayList<>() : new ArrayList<>(panelMembers);
        int listTop = y + 4;
        backPainters.add((g, mx, my) -> g.text(this.font, "Members - " + info.members().size(), x + 2, listTop - 2, 0xFFA3A6AA, false));
        y = listTop + 12;
        int visible = Math.max(1, (barTop - 4 - y) / SB_ROW);
        panelScroll = Math.max(0, Math.min(panelScroll, Math.max(0, members.size() - visible)));
        for (int i = panelScroll; i < Math.min(members.size(), panelScroll + visible); i++) {
            UserRecord member = members.get(i);
            boolean leader = member.uuid().equals(info.leaderUuid());
            boolean admin = info.isAdmin(member.uuid());
            UUID memberUuid = member.uuid();
            addPersonRow(x, y, w, memberUuid, member.username(), member, leader, admin,
                    chatTarget == ChatTarget.DIRECT && memberUuid.equals(chatFriendUuid), 0, false, () -> {
                if (memberUuid.equals(me)) {
                    return;
                }
                if (chatTarget == ChatTarget.DIRECT && memberUuid.equals(chatFriendUuid)) {
                    chatTarget = info.isGroup() ? ChatTarget.GROUP : ChatTarget.PARTY;
                    chatGroupId = info.isGroup() ? info.partyId() : chatGroupId;
                    chatScroll = 0;
                    lastKnownTranscriptSize = -1;
                } else {
                    openDirectChat(memberUuid, member.username());
                    friendsOpen = false;
                }
                rebuildAll();
            }, info.isGroup() ? PersonContext.GROUP : PersonContext.PARTY);
            y += SB_ROW;
        }
    }

    private void addPanelButton(int x, int y, int w, String label, Runnable action) {
        Rect rect = new Rect(x, y, w, 22);
        frontPainters.add((g, mx, my) -> {
            drawButtonBox(g, x, y, w, 22, 0xFF3A3D45, rect.has(mx, my));
            g.text(this.font, label, x + 8, y + 7, 0xFFFFFFFF, true);
        });
        zone(rect, null, action);
    }

    private void buildBottomBar(int barTop) {
        SocialService service = SocialService.get();
        UUID me = PlayerIdentity.localUuid();
        String name = PlayerIdentity.localUsername();
        Presence presence = service.localPresence();
        PlayerHeadIcon head = new PlayerHeadIcon(8, barTop + 10, me, name, presence, false, true);
        Rect identity = new Rect(4, barTop + 4, sidebarW() - 4 - 3 * 24 - 8, barH() - 8);
        frontPainters.add((g, mx, my) -> {
            head.extractRenderState(g, mx, my, 0f);
            g.text(this.font, fit(name, identity.w() - 30), 30, barTop + 8, 0xFFFFFFFF, true);
            g.text(this.font, presence.display(), 30, barTop + 19, 0xFFA3A6AA, false);
        });
        int bx = sidebarW() - 3 * 24 - 2;
        addBarIcon(bx, barTop + 6, GEAR_ART, GEAR_PALETTE, 13, 13, 1, 0, "Settings", () -> {
            settingsPage = SettingsPage.MAIN;
            settingsScroll = 0;
            rebuildAll();
        });
        addBarIcon(bx + 24, barTop + 6, STEVE_ART, STEVE_PALETTE, 9, 16, 1, 0, "Skin changer", () ->
                Minecraft.getInstance().setScreenAndShow(new SkinLibraryScreen(this)));
        addBarIcon(bx + 48, barTop + 6, PAINTING_ART, PAINTING_PALETTE, 13, 14, 1, 0, "Screenshots", () ->
                Minecraft.getInstance().setScreenAndShow(new ScreenshotsScreen(this, null)));
    }

    private void addBarIcon(int x, int y, String[] art, Map<Character, Integer> colors, int artW, int artH, int scale,
                            int fitSize, String tooltip, Runnable action) {
        Rect rect = new Rect(x, y, 22, 22);
        frontPainters.add((g, mx, my) -> {
            boolean hovered = rect.has(mx, my);
            if (hovered) {
                fillRounded(g, x, y, 22, 22, 0x33FFFFFF);
                hoverTooltip = tooltip;
            }
            float lit = hovered ? 0.28f : 0f;
            if (fitSize > 0) {
                drawArtFit(g, x + (22 - fitSize) / 2, y + (22 - fitSize) / 2, art, colors, fitSize, lit);
            } else {
                drawArtLit(g, x + (22 - artW * scale) / 2, y + (22 - artH * scale) / 2, art, colors, scale, lit);
            }
        });
        zone(rect, null, action);
    }

    private void buildFriendsPanel() {
        SocialService service = SocialService.get();
        int x = midX0();
        int w = midWidth();
        int top = 8;
        int rightEdge = x + w;
        backPainters.add((g, mx, my) -> g.text(this.font, "Friends", x, top + 2, 0xFFFFFFFF, true));

        if (staticSidebar) {
            String shown = addFriendDraft.isEmpty() ? "Add a friend by username..." : addFriendDraft;
            int shade = addFriendDraft.isEmpty() ? 0xFF8A8D91 : 0xFFFFFFFF;
            int boxW = Math.max(80, w - 96);
            frontPainters.add((g, mx, my) -> {
                g.fill(x, top + 16, x + boxW, top + 34, 0xFF000000);
                g.fill(x + 1, top + 17, x + boxW - 1, top + 33, 0xFF1E1F22);
                g.text(this.font, fit(shown, boxW - 10), x + 5, top + 21, shade, false);
            });
        } else {
            addFriendBox = new EditBox(this.font, x, top + 16, Math.max(80, w - 96), 18, Component.literal("Add friend"));
            addFriendBox.setMaxLength(32);
            addFriendBox.setHint(Component.literal("Add a friend by username..."));
            addFriendBox.setValue(addFriendDraft);
            addFriendBox.setResponder(text -> addFriendDraft = text);
            addRenderableOnly(caldoris.hearth.client.HomeStyle.field(addFriendBox));
            addOurWidget(addFriendBox);
        }
        textButton(x + Math.max(80, w - 96) + 4, top + 16, 90, 18, "Add Friend", () -> {
            String name = addFriendDraft.trim();
            if (name.isEmpty()) {
                return;
            }
            service.sendFriendRequest(name, () -> {
                addFriendDraft = "";
                friendsNote = "Friend request sent to " + name + ".";
                rebuildAll();
            }, error -> {
                friendsNote = error;
                rebuildAll();
            });
        });

        int tabY = top + 40;
        String[] tabs = {"Friends", "Requests (" + (service.incomingRequestsSnapshot().size() + service.outgoingRequestsSnapshot().size()) + ")",
                "Blocked (" + service.blockedSnapshot().size() + ")"};
        int tx = x;
        for (int i = 0; i < tabs.length; i++) {
            int index = i;
            int tw = this.font.width(tabs[i]) + 16;
            Rect rect = new Rect(tx, tabY, tw, 18);
            boolean selected = friendsTab == i;
            String label = tabs[i];
            frontPainters.add((g, mx, my) -> {
                drawButtonBox(g, rect.x(), rect.y(), tw, 18, selected ? HomeStyle.FILL : 0xFF3A3D45, rect.has(mx, my));
                g.text(this.font, label, rect.x() + 8, rect.y() + 5, 0xFFFFFFFF, true);
            });
            zone(rect, null, () -> {
                friendsTab = index;
                friendsScroll = 0;
                friendsNote = "";
                rebuildAll();
            });
            tx += tw + 4;
        }
        if (friendsTab == 0) {
            String filterLabel = friendsOnlineOnly ? "Showing: Online" : "Showing: All";
            int fw = this.font.width(filterLabel) + 16;
            textButton(rightEdge - fw, tabY, fw, 18, filterLabel, () -> {
                friendsOnlineOnly = !friendsOnlineOnly;
                friendsScroll = 0;
                rebuildAll();
            });
        }
        int noteY = tabY + 24;
        if (!friendsNote.isEmpty()) {
            String note = friendsNote;
            backPainters.add((g, mx, my) -> g.text(this.font, fit(note, w), x, noteY, 0xFFFFD166, false));
        }
        int listTop = noteY + 14;
        int rowH = 28;
        int visible = Math.max(1, (this.height - 8 - listTop) / rowH);

        if (friendsTab == 0) {
            List<UserRecord> friends = new ArrayList<>();
            long serverNow = service.serverNowMillis();
            for (UserRecord friend : service.friendsSnapshot()) {
                Presence presence = friend.effectivePresence(serverNow, SocialService.PRESENCE_STALE_AFTER_MILLIS);
                if (!friendsOnlineOnly || presence != Presence.OFFLINE) {
                    friends.add(friend);
                }
            }
            friends.sort((a, b) -> {
                boolean ao = a.effectivePresence(serverNow, SocialService.PRESENCE_STALE_AFTER_MILLIS) != Presence.OFFLINE;
                boolean bo = b.effectivePresence(serverNow, SocialService.PRESENCE_STALE_AFTER_MILLIS) != Presence.OFFLINE;
                if (ao != bo) {
                    return ao ? -1 : 1;
                }
                return a.username().compareToIgnoreCase(b.username());
            });
            friendsScroll = Math.max(0, Math.min(friendsScroll, Math.max(0, friends.size() - visible)));
            if (friends.isEmpty()) {
                int emptyY = listTop + 6;
                String empty = service.friendsLoaded() ? (friendsOnlineOnly ? "Nobody is online right now." : "No friends yet - add one above.") : "Loading...";
                backPainters.add((g, mx, my) -> g.text(this.font, empty, x, emptyY, 0xFFA3A6AA, false));
            }
            int y = listTop;
            for (int i = friendsScroll; i < Math.min(friends.size(), friendsScroll + visible); i++) {
                UserRecord friend = friends.get(i);
                addFriendRow(x, y, w, friend, serverNow);
                y += rowH;
            }
        } else if (friendsTab == 1) {
            service.markFriendRequestsViewed();
            List<FriendRequest> incoming = new ArrayList<>(service.incomingRequestsSnapshot());
            List<FriendRequest> outgoing = new ArrayList<>(service.outgoingRequestsSnapshot());
            int total = incoming.size() + outgoing.size();
            friendsScroll = Math.max(0, Math.min(friendsScroll, Math.max(0, total - visible)));
            if (total == 0) {
                int emptyY = listTop + 6;
                backPainters.add((g, mx, my) -> g.text(this.font, "No pending friend requests.", x, emptyY, 0xFFA3A6AA, false));
            }
            int y = listTop;
            for (int i = friendsScroll; i < Math.min(total, friendsScroll + visible); i++) {
                boolean isIncoming = i < incoming.size();
                FriendRequest request = isIncoming ? incoming.get(i) : outgoing.get(i - incoming.size());
                String label = isIncoming ? request.fromUsername() + " wants to be your friend" : "Sent to " + request.toUsername();
                int ry = y;
                backPainters.add((g, mx, my) -> {
                    fillRounded(g, x, ry, rightEdge - x, rowH - 2, 0x22FFFFFF);
                    g.text(this.font, fit(label, w - 150), x + 8, ry + 9, 0xFFFFFFFF, true);
                });
                if (isIncoming) {
                    textButton(rightEdge - 140, ry + 4, 66, 18, "Accept", () -> service.acceptFriendRequest(request, this::rebuildAll));
                    textButton(rightEdge - 70, ry + 4, 66, 18, "Decline", () -> service.declineFriendRequest(request, this::rebuildAll));
                } else {
                    textButton(rightEdge - 70, ry + 4, 66, 18, "Cancel", () -> service.cancelFriendRequest(request, this::rebuildAll));
                }
                y += rowH;
            }
        } else {
            List<BlockedPlayer> blocked = service.blockedSnapshot();
            friendsScroll = Math.max(0, Math.min(friendsScroll, Math.max(0, blocked.size() - visible)));
            if (blocked.isEmpty()) {
                int emptyY = listTop + 6;
                backPainters.add((g, mx, my) -> g.text(this.font, "You haven't blocked anyone.", x, emptyY, 0xFFA3A6AA, false));
            }
            int y = listTop;
            for (int i = friendsScroll; i < Math.min(blocked.size(), friendsScroll + visible); i++) {
                BlockedPlayer player = blocked.get(i);
                int ry = y;
                backPainters.add((g, mx, my) -> {
                    fillRounded(g, x, ry, rightEdge - x, rowH - 2, 0x22FFFFFF);
                    g.text(this.font, fit(player.name(), w - 100), x + 8, ry + 9, 0xFFFFFFFF, true);
                });
                textButton(rightEdge - 70, ry + 4, 66, 18, "Unblock", () -> service.unblockPlayer(player.uuid(), this::rebuildAll));
                y += rowH;
            }
        }
    }

    private void addFriendRow(int x, int y, int w, UserRecord friend, long serverNow) {
        Presence presence = friend.effectivePresence(serverNow, SocialService.PRESENCE_STALE_AFTER_MILLIS);
        Rect row = new Rect(x, y, w, 26);
        PlayerHeadIcon head = new PlayerHeadIcon(x + 6, y + 5, friend.uuid(), friend.username(), presence, false, true);
        int gearX = x + w - 24;
        Rect gearRect = new Rect(gearX, y + 3, 20, 20);
        String status;
        switch (presence) {
            case ONLINE: status = "Online"; break;
            case DO_NOT_DISTURB: status = "Do Not Disturb"; break;
            case OFFLINE: status = "Offline"; break;
            default: throw new IllegalStateException("Unhandled: " + (presence));
        }
        frontPainters.add((g, mx, my) -> {
            fillRounded(g, x, y, w, 26, row.has(mx, my) ? 0x44FFFFFF : 0x22FFFFFF);
            head.extractRenderState(g, mx, my, 0f);
            String shownName = fit(friend.username(), w - 170);
            g.text(this.font, shownName, x + 30, y + 9, presence == Presence.OFFLINE ? 0xFFB5B8BC : 0xFFFFFFFF, true);
            SocialService.PresenceNote note = SocialService.get().presenceNote(friend);
            if (note != null) {
                int noteX = x + 30 + this.font.width(shownName);
                int room = gearX - 8 - this.font.width(status) - 26 - noteX;
                if (room > 24) {
                    g.text(this.font, fit(" - " + lowerFirst(note.text()), room), noteX, y + 9, note.playing() ? NOTE_GREEN : NOTE_GRAY, false);
                }
            }
            g.text(this.font, status, gearX - 8 - this.font.width(status), y + 9, 0xFFA3A6AA, false);
            if (SocialService.get().isMuted("D:" + friend.uuid())) {
                drawMuted(g, gearX - 8 - this.font.width(status) - 15, y + 9);
            }
            if (gearRect.has(mx, my)) {
                g.fill(gearX, y + 3, gearX + 20, y + 23, 0x55FFFFFF);
            }
            drawArtLit(g, gearX + 3, y + 6, GEAR_ART, GEAR_PALETTE, 1, gearRect.has(mx, my) ? 0.28f : 0f);
        });
        zone(row, null, () -> {
            openDirectChat(friend.uuid(), friend.username());
            friendsOpen = false;
            rebuildAll();
        }, () -> openPersonMenu(friend.uuid(), friend.username(), PersonContext.FRIEND));
        zone(gearRect, null, () -> openPersonMenu(friend.uuid(), friend.username(), PersonContext.FRIEND));
    }

    private void openMenu(String title, String note, java.util.function.Supplier<List<MenuItem>> items) {
        menuBack = null;
        menuTitle = title;
        menuNote = note == null ? "" : note;
        menuSupplier = items;
        goToSettingsPage(SettingsPage.MENU);
    }

    private void closeMenus() {
        menuBack = null;
        goToSettingsPage(SettingsPage.NONE);
    }

    private void buildMenuPage() {
        List<MenuItem> items = menuSupplier == null ? Compat.listOf() : menuSupplier.get();
        settingsTitle = menuTitle;
        int y = settingsTopNoted(items.size() + 1);
        settingsTitleY = y - 26;
        settingsNote = menuNote;
        for (MenuItem item : items) {
            Button button = settingsButton(y, item.label(), item.action(), item.rightAction());
            button.active = item.enabled();
            y += SETTINGS_STEP;
        }
        if (menuBack != null) {
            settingsButton(y, "Back", this::menuGoBack);
        } else {
            settingsButton(y, "Close", this::closeMenus);
        }
    }

    private Runnable menuBack;

    private void menuGoBack() {
        Runnable back = menuBack;
        menuBack = null;
        if (back != null) {
            back.run();
        } else {
            closeMenus();
        }
    }

    private void openPick(String title, String note, List<MenuItem> items) {
        menuTitle = title;
        menuNote = note == null ? "" : note;
        pickItems = items;
        settingsScroll = 0;
        goToSettingsPage(SettingsPage.PICK);
    }

    private void buildPickPage() {
        settingsTitle = menuTitle;
        int visible = Math.max(1, Math.min(pickItems.size(), settingsListVisible() - 1));
        List<MenuItem> shown = searched(pickItems, MenuItem::label);
        boolean scrolls = shown.size() > visible;
        int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 2);
        settingsTitleY = y - 26;
        settingsNote = pickItems.isEmpty() ? "Nothing here yet." : menuNote;
        settingsScroll = clampScroll(settingsScroll, shown.size(), visible);
        int x = (this.width - SETTINGS_WIDTH) / 2;
        addListSearch(y);
        y += SETTINGS_STEP;
        if (shown.isEmpty()) {
            Button none = settingsButtonAt(x, y, SETTINGS_WIDTH, "Nothing to show", () -> { }, null);
            none.active = false;
            y += SETTINGS_STEP;
        }
        for (int i = settingsScroll; i < settingsScroll + visible && i < shown.size(); i++) {
            MenuItem item = shown.get(i);
            Button button = settingsButtonAt(x, y, SETTINGS_WIDTH, item.label(), item.action(), null);
            button.active = item.enabled();
            y += SETTINGS_STEP;
        }
        if (scrolls) {
            y = addSettingsScroller(y, shown.size(), visible);
        }
        settingsButton(y, "Close", this::closeMenus);
    }

    private void openPersonMenu(UUID uuid, String name, PersonContext context) {
        SocialService service = SocialService.get();
        UUID me = PlayerIdentity.localUuid();
        if (uuid.equals(me)) {
            return;
        }
        openMenu(name, "", () -> {
            List<MenuItem> items = new ArrayList<>();
            UserRecord friend = null;
            for (UserRecord candidate : service.friendsSnapshot()) {
                if (candidate.uuid().equals(uuid)) {
                    friend = candidate;
                }
            }
            boolean isFriend = friend != null;
            boolean blocked = service.isBlocked(uuid);
            if (!blocked) {
                items.add(new MenuItem("Notifications & sounds", true,
                        () -> openPersonSounds(uuid, name, () -> openPersonMenu(uuid, name, context))));
                if (service.mayMuteChats()) {
                    items.add(new MenuItem(service.isMuted("D:" + uuid) ? "Unmute messages" : "Mute messages", true, () -> {
                        service.toggleMute("D:" + uuid);
                        openPersonMenu(uuid, name, context);
                    }));
                }
            }
            if (!blocked && service.canMessage(uuid, friend)) {
                items.add(new MenuItem("Open Chat", true, () -> {
                    openDirectChat(uuid, name);
                    friendsOpen = false;
                    closeMenus();
                }));
            }
            if (!blocked) {
                if (isFriend) {
                    items.add(new MenuItem("Unfriend", true, () -> service.unfriend(uuid, () -> {
                        closeMenus();
                    })));
                } else {
                    items.add(new MenuItem("Add Friend", true, () -> service.sendFriendRequest(name, () -> {
                        friendsNote = "Friend request sent to " + name + ".";
                        closeMenus();
                    }, error -> {
                        friendsNote = error;
                        closeMenus();
                    })));
                }
                PartyInfo party = service.currentParty();
                if (party != null && !party.members().contains(uuid) && service.canInviteToParty(uuid, friend)) {
                    items.add(new MenuItem("Invite to Guild", true, () -> service.inviteFriendToParty(uuid, this::closeMenus)));
                }
                List<GroupChats.GroupView> invitable = new ArrayList<>();
                for (GroupChats.GroupView group : service.groups().groups()) {
                    if (!group.info().members().contains(uuid) && group.info().canInvite(me)) {
                        invitable.add(group);
                    }
                }
                if (!invitable.isEmpty()) {
                    items.add(new MenuItem("Invite to Group Chat...", true, () -> {
                        List<MenuItem> picks = new ArrayList<>();
                        for (GroupChats.GroupView group : invitable) {
                            picks.add(new MenuItem(group.info().displayName(), true,
                                    () -> service.inviteFriendToGroup(group.info().partyId(), uuid, this::closeMenus)));
                        }
                        openPick("Invite " + name + " to...", "", picks);
                    }));
                }
                if (isFriend && service.canInviteToGame(uuid, friend)) {
                    items.add(new MenuItem("Invite to Game", true, () -> service.sendGameInvite(uuid, name, this::closeMenus)));
                }
                String address = friend == null ? null : service.joinAddressFor(friend);
                if (address != null) {
                    UserRecord target = friend;
                    items.add(new MenuItem("Join Game", true, () -> JoinHelper.joinAddress(this, address, name, target.uuid())));
                }
            }
            List<MenuItem> roles = new ArrayList<>();
            PartyInfo party = service.currentParty();
            if (context == PersonContext.PARTY && party != null) {
                boolean iLead = isMe(party.leaderUuid());
                boolean iModerate = party.canModerate(me);
                boolean ordinary = party.isOrdinaryMember(uuid);
                if (iLead && party.members().contains(uuid)) {
                    boolean isAdminNow = party.isAdmin(uuid);
                    roles.add(new MenuItem(isAdminNow ? "Remove Admin" : "Make Admin", true,
                            () -> service.setPartyAdmin(uuid, !isAdminNow, this::closeMenus)));
                    if (isAdminNow) {
                        boolean parent = party.canParent(uuid);
                        roles.add(new MenuItem(parent ? "Remove parent permissions" : "Give parent permissions", true,
                                () -> service.setParentPermission(uuid, !parent, this::closeMenus)));
                    }
                    roles.add(new MenuItem("Make Guild Leader", true, () -> openConfirm("Make " + name + " the guild leader?",
                            Compat.listOf("You will no longer be the leader.", "They can hand it back to you later."),
                            () -> service.promoteToLeader(uuid, this::closeMenus))));
                }
                if (iModerate && ordinary) {
                    roles.add(new MenuItem("Parental Controls...", true, () -> {
                        goToSettingsPage(SettingsPage.PARENTAL_EDIT);
                        parentalLoad(name);
                    }));
                }
                if (iLead || (iModerate && ordinary)) {
                    roles.add(new MenuItem("Kick from Guild", true, () -> service.kickFromParty(uuid, this::closeMenus)));
                }
            }
            if (context == PersonContext.GROUP && sidebarGroupId != null) {
                PartyInfo group = service.groups().info(sidebarGroupId);
                if (group != null && isMe(group.leaderUuid())) {
                    roles.add(new MenuItem("Make Group Leader", true, () -> openConfirm("Make " + name + " the leader?",
                            Compat.listOf("You will become an ordinary member."),
                            () -> service.makeGroupLeader(group.partyId(), uuid, this::closeMenus))));
                    roles.add(new MenuItem("Remove from Group", true, () -> service.kickFromGroup(group.partyId(), uuid, this::closeMenus)));
                }
            }
            items.add(new MenuItem(blocked ? "Unblock" : "Block", true, () -> {
                if (blocked) {
                    service.unblockPlayer(uuid, this::closeMenus);
                } else {
                    askBlock(uuid, name, () -> { });
                }
            }));
            items.add(new MenuItem("Report", true, () -> openReport(uuid, name)));
            if (!roles.isEmpty()) {
                String where = context == PersonContext.PARTY ? "Guild" : "Group chat";
                items.add(new MenuItem(where + " options...", true, () -> {
                    openMenu(name + " - " + where.toLowerCase(java.util.Locale.ROOT), "", () -> roles);
                    menuBack = () -> openPersonMenu(uuid, name, context);
                }));
            }
            return items;
        });
    }

    private void openPartySettings() {
        SocialService service = SocialService.get();
        PartyInfo party = service.currentParty();
        if (party == null) {
            return;
        }
        UUID me = PlayerIdentity.localUuid();
        openMenu(partyTitle(party), "", () -> {
            PartyInfo current = service.currentParty();
            List<MenuItem> items = new ArrayList<>();
            if (current == null) {
                return items;
            }
            boolean iLead = isMe(current.leaderUuid());
            if (iLead) {
                InviteMode[] modes = {InviteMode.LEADER_ONLY, InviteMode.LEADER_AND_ADMINS, InviteMode.ANYONE};
                String[] names = {"Leader", "Admins", "Everyone"};
                int index = 0;
                for (int i = 0; i < modes.length; i++) {
                    if (modes[i] == current.inviteMode()) {
                        index = i;
                    }
                }
                InviteMode next = modes[(index + 1) % modes.length];
                InviteMode previous = modes[(index + modes.length - 1) % modes.length];
                items.add(new MenuItem("Who can invite: " + names[index], true,
                        () -> service.updateInviteMode(next, this::rebuildAll),
                        () -> service.updateInviteMode(previous, this::rebuildAll)));
            }
            if (current.canModerate(me)) {
                items.add(new MenuItem("Icon & Color...", true, () -> openLookEditor(current.partyId(), false, false, current)));
                items.add(new MenuItem("Parental Controls...", true, () -> goToSettingsPage(SettingsPage.PARENTAL)));
            }
            items.add(new MenuItem("Leave Guild", true, () -> {
                Runnable leave = () -> service.leaveParty(() -> {
                    sidebarMode = SidebarMode.HOME;
                    if (chatTarget == ChatTarget.PARTY) {
                        chatTarget = ChatTarget.NONE;
                    }
                    closeMenus();
                });
                if (service.isControlledByMyParty()) {
                    openConfirm("Leave this guild?", Compat.listOf("Your guild has parental controls on you.",
                            "If you leave, they stay on for 48 hours.", "(A leader or admin can lift them sooner.)"), leave);
                } else {
                    leave.run();
                }
            }));
            return items;
        });
    }

    private void openGroupSettings(String groupId) {
        SocialService service = SocialService.get();
        openMenu("Group settings", "", () -> {
            PartyInfo group = service.groups().info(groupId);
            List<MenuItem> items = new ArrayList<>();
            if (group == null) {
                return items;
            }
            boolean iLead = isMe(group.leaderUuid());
            if (iLead) {
                items.add(new MenuItem("Name, Icon & Color...", true, () -> openLookEditor(groupId, true, true, group)));
            }
            if (group.canInvite(PlayerIdentity.localUuid())) {
                items.add(new MenuItem("Invite a friend...", true, () -> openInvitePick(group)));
            }
            items.add(new MenuItem("Leave Group", true, () -> openConfirm("Leave " + group.displayName() + "?",
                    Compat.listOf("You'll stop getting its messages.", "Someone in it can invite you back."),
                    () -> service.leaveGroup(groupId, () -> {
                        sidebarMode = SidebarMode.HOME;
                        if (chatTarget == ChatTarget.GROUP) {
                            chatTarget = ChatTarget.NONE;
                        }
                        closeMenus();
                    }))));
            return items;
        });
    }

    private void openInvitePick(PartyInfo info) {
        SocialService service = SocialService.get();
        List<MenuItem> picks = new ArrayList<>();
        for (UserRecord friend : service.friendsSnapshot()) {
            if (info.members().contains(friend.uuid()) || service.isBlocked(friend.uuid())) {
                continue;
            }
            if (info.isGroup()) {
                picks.add(new MenuItem("Invite " + friend.username(), true,
                        () -> service.inviteFriendToGroup(info.partyId(), friend.uuid(), this::closeMenus)));
            } else {
                picks.add(new MenuItem("Invite " + friend.username(), service.canInviteToParty(friend.uuid(), friend),
                        () -> service.inviteFriendToParty(friend.uuid(), this::closeMenus)));
            }
        }
        openPick("Invite a friend", info.isGroup() ? "They get an invite they can accept." : "", picks);
    }

    private void openLookEditor(String partyId, boolean isGroup, boolean canRename, PartyInfo info) {
        lookPartyId = partyId;
        lookIsGroup = isGroup;
        lookCanRename = canRename;
        lookName = info.name() == null ? "" : info.name();
        lookIcon = info.icon() == null ? "" : info.icon();
        lookColor = Math.floorMod(info.color(), 16);
        goToSettingsPage(SettingsPage.ICON);
    }

    private void buildIconPage() {
        SocialService service = SocialService.get();
        settingsTitle = lookIsGroup ? "Group name, icon & color" : "Guild icon & color";
        int rows = 3 + (lookCanRename ? 1 : 0);
        int y = settingsTopNoted(rows);
        settingsTitleY = y - 26;
        settingsNote = "Leave the icon empty for the automatic letters.";
        int x = (this.width - SETTINGS_WIDTH) / 2;
        if (lookCanRename) {
            EditBox nameBox = new EditBox(this.font, x, y, SETTINGS_WIDTH, 20, Component.literal("Name"));
            nameBox.setMaxLength(30);
            nameBox.setHint(Component.literal("Group name"));
            nameBox.setValue(lookName);
            nameBox.setResponder(text -> lookName = text);
            addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
            addOurWidget(nameBox);
            y += SETTINGS_STEP;
        }
        EditBox iconBox = new EditBox(this.font, x, y, SETTINGS_WIDTH - 90, 20, Component.literal("Icon"));
        iconBox.setMaxLength(4);
        iconBox.setHint(Component.literal("Icon letters (up to 4)"));
        iconBox.setValue(lookIcon);
        iconBox.setResponder(text -> lookIcon = text);
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(iconBox));
        addOurWidget(iconBox);
        settingsBox = iconBox;
        PartyInfo shown = lookIsGroup ? service.groups().info(lookPartyId) : service.currentParty();
        String preview = Compat.isBlank(lookIcon) ? PartyInfo.defaultBadge(Compat.isBlank(lookName) && shown != null ? partyTitle(shown) : (Compat.isBlank(lookName) ? "?" : lookName)) : lookIcon;
        int previewColor = BADGE_COLORS[lookColor];
        int px = x + SETTINGS_WIDTH - 86;
        int py = y;
        frontPainters.add((g, mx, my) -> {
            fillRounded(g, px, py, 86, 20, previewColor);
            drawBadgeText(g, preview, px, py, 86, 20, 0xFFFFFFFF);
        });
        y += SETTINGS_STEP;
        Runnable nextColor = () -> {
            lookColor = (lookColor + 1) % 16;
            rebuildAll();
        };
        Runnable previousColor = () -> {
            lookColor = (lookColor + 15) % 16;
            rebuildAll();
        };
        settingsButton(y, "Color: " + (lookColor + 1) + " of 16 (click to change)", nextColor, previousColor);
        y += SETTINGS_STEP;
        settingsButton(y, "Save", () -> {
            Runnable done = () -> goToSettingsPage(SettingsPage.NONE);
            if (lookIsGroup && lookCanRename && !lookName.trim().isEmpty()) {
                service.renameGroup(lookPartyId, lookName, () -> service.savePartyLook(lookPartyId, lookIcon, lookColor, done));
            } else {
                service.savePartyLook(lookPartyId, lookIcon, lookColor, done);
            }
        });
    }

    private void openNewGroupModal() {
        newGroupPicks.clear();
        newGroupName = "";
        searchTyping = false;
        settingsScroll = 0;
        goToSettingsPage(SettingsPage.NEW_GROUP);
    }

    private void buildNewGroupPage() {
        SocialService service = SocialService.get();
        settingsTitle = "New group chat";
        List<UserRecord> friends = new ArrayList<>();
        for (UserRecord friend : service.friendsSnapshot()) {
            if (!service.isBlocked(friend.uuid())) {
                friends.add(friend);
            }
        }
        int visible = Math.max(1, Math.min(friends.size(), settingsListVisible() - 2));
        List<UserRecord> shown = searched(friends, UserRecord::username);
        boolean scrolls = shown.size() > visible;
        int y = settingsTopNoted(3 + visible + (scrolls ? 1 : 0) + 1);
        settingsTitleY = y - 26;
        settingsNote = "Pick a name and who to invite - they get an invite to accept.";
        int x = (this.width - SETTINGS_WIDTH) / 2;
        EditBox nameBox = new EditBox(this.font, x, y, SETTINGS_WIDTH, 20, Component.literal("Group name"));
        nameBox.setMaxLength(30);
        nameBox.setHint(Component.literal("Group name"));
        nameBox.setValue(newGroupName);
        nameBox.setResponder(text -> newGroupName = text);
        addRenderableOnly(caldoris.hearth.client.HomeStyle.field(nameBox));
        addOurWidget(nameBox);
        settingsBox = nameBox;
        y += SETTINGS_STEP;
        addListSearch(y);
        y += SETTINGS_STEP;
        settingsScroll = clampScroll(settingsScroll, shown.size(), visible);
        for (int i = settingsScroll; i < settingsScroll + visible && i < shown.size(); i++) {
            UserRecord friend = shown.get(i);
            boolean picked = newGroupPicks.contains(friend.uuid());
            settingsButtonAt(x, y, SETTINGS_WIDTH, (picked ? "[x] " : "[  ] ") + friend.username(), () -> {
                if (!newGroupPicks.remove(friend.uuid())) {
                    newGroupPicks.add(friend.uuid());
                }
                rebuildAll();
            }, null);
            y += SETTINGS_STEP;
        }
        if (scrolls) {
            y = addSettingsScroller(y, shown.size(), visible);
        }
        settingsButton(y, "Create", () -> {
            String name = newGroupName.trim();
            if (name.isEmpty()) {
                settingsNote = "Give the group a name first.";
                rebuildAll();
                return;
            }
            List<UUID> invites = new ArrayList<>(newGroupPicks);
            service.createGroup(name, id -> {
                for (UUID invitee : invites) {
                    service.inviteFriendToGroup(id, invitee, () -> { });
                }
                goToSettingsPage(SettingsPage.NONE);
                openGroupSidebar(id);
            });
        });
        y += SETTINGS_STEP;
        settingsButton(y, "Cancel", this::closeMenus);
    }

    private void drawSidebarBack(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        hoverTooltip = null;
        for (Painter painter : backPainters) {
            painter.paint(graphics, mouseX, mouseY);
        }
    }

    private void drawSidebarFront(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (Painter painter : frontPainters) {
            painter.paint(graphics, mouseX, mouseY);
        }
        if (hoverTooltip != null) {
            HomeStyle.tip(graphics, this.font, hoverTooltip, TIPS.get(hoverTooltip), mouseX, mouseY, this.width, this.height);
        }
    }

    private boolean handleZoneClick(double mouseX, double mouseY, int button) {
        if (button != 0 && button != 1) {
            return false;
        }
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone zone = zones.get(i);
            if (zone.rect().has(mouseX, mouseY) && (zone.gate() == null || zone.gate().has(mouseX, mouseY))) {
                Runnable action = button == 0 ? zone.action() : zone.rightAction();
                if (action != null) {
                    action.run();
                    return true;
                }
                if (button == 1) {
                    continue;
                }
            }
        }
        return false;
    }

    private boolean handleSidebarScroll(double mouseX, double mouseY, double amount) {
        int step = amount > 0 ? -1 : 1;
        if (friendsOpen && mouseX >= midX0()) {
            friendsScroll = Math.max(0, friendsScroll + step);
            rebuildAll();
            return true;
        }
        if (mouseX < RAIL_WIDTH) {
            railScroll = Math.max(0, railScroll + step);
            rebuildAll();
            return true;
        }
        if (mouseX < sidebarW()) {
            panelScroll = Math.max(0, panelScroll + step);
            rebuildAll();
            return true;
        }
        return false;
    }

    private boolean handleSidebarEnter() {
        if (sidebarSearch == null || !sidebarSearch.isFocused() || friendsOpen) {
            return false;
        }
        String name = sidebarSearch.getValue().trim();
        if (name.isEmpty()) {
            return true;
        }
        sidebarSearchDraft = "";
        SocialService service = SocialService.get();
        service.openOtherChat(name, record -> {
            selectOther(record.uuid(), record.username());
        }, error -> rebuildAll());
        return true;
    }

    private enum SettingsPage {NONE, MAIN, NOTIFICATIONS, SOUND_EDIT, PEOPLE_SOUNDS, PERSON_SOUNDS, PARENTAL, PARENTAL_EDIT, PARENTAL_APPROVALS, MOD_HIDER,
        BLOCKED, REPORT, GROUP, GROUP_MEMBERS, GROUP_INVITE, MENU, PICK, NEW_GROUP, ICON}

    private static final class RightClick {
        private final int x;
        private final int y;
        private final int w;
        private final int h;
        private final Runnable action;

        public RightClick(int x, int y, int w, int h, Runnable action) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }

        public int x() { return x; }

        public int y() { return y; }

        public int w() { return w; }

        public int h() { return h; }

        public Runnable action() { return action; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RightClick)) return false;
            RightClick that = (RightClick) o;
            return x == that.x && y == that.y && w == that.w && h == that.h && java.util.Objects.equals(action, that.action);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { x, y, w, h, action });
        }

        @Override
        public String toString() {
            return "RightClick[" + "x=" + x + ", " + "y=" + y + ", " + "w=" + w + ", " + "h=" + h + ", " + "action=" + action + "]";
        }
    }

    private static final class Person {
        private final UUID uuid;
        private final String name;

        public Person(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public UUID uuid() { return uuid; }

        public String name() { return name; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Person)) return false;
            Person that = (Person) o;
            return java.util.Objects.equals(uuid, that.uuid) && java.util.Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { uuid, name });
        }

        @Override
        public String toString() {
            return "Person[" + "uuid=" + uuid + ", " + "name=" + name + "]";
        }
    }

    private SettingsPage settingsPage = SettingsPage.NONE;
    private final List<Button> settingsButtons = new ArrayList<>();
    private final List<Button> dropdownButtons = new ArrayList<>();
    private static final class Choice {
        private final String text;
        private final String desc;
        private final boolean selected;
        private final Runnable pick;

        public Choice(String text, String desc, boolean selected, Runnable pick) {
            this.text = text;
            this.desc = desc;
            this.selected = selected;
            this.pick = pick;
        }

        public String text() { return text; }

        public String desc() { return desc; }

        public boolean selected() { return selected; }

        public Runnable pick() { return pick; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Choice)) return false;
            Choice that = (Choice) o;
            return java.util.Objects.equals(text, that.text) && java.util.Objects.equals(desc, that.desc) && selected == that.selected && java.util.Objects.equals(pick, that.pick);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { text, desc, selected, pick });
        }

        @Override
        public String toString() {
            return "Choice[" + "text=" + text + ", " + "desc=" + desc + ", " + "selected=" + selected + ", " + "pick=" + pick + "]";
        }
    }

    private static Choice opt(String text, boolean selected, Runnable pick) {
        return new Choice(text, null, selected, pick);
    }

    private static Choice opt(String text, String desc, boolean selected, Runnable pick) {
        return new Choice(text, desc, selected, pick);
    }

    private boolean dropOpen;
    private List<Choice> dropChoices = Compat.listOf();
    private int dropX;
    private int dropY;
    private int dropW;
    private int dropH;
    private int dropScroll;
    private static final int DROP_ROW = 16;
    private static final int DROP_MAX = 8;
    private String settingsNote = "";
    private EditBox settingsBox;
    private String settingsDraft = "";
    private String listSearch = "";
    private EditBox listSearchBox;
    private boolean searchTyping = true;
    private UUID parentalTarget;
    private String parentalTargetName = "";
    private final Map<String, String> parentalDraft = new java.util.LinkedHashMap<>();
    private List<SocialService.ParentalPerson> parentalPeople = Compat.listOf();
    private List<caldoris.hearth.backend.SocialBackend.Approval> parentalApprovals = Compat.listOf();
    private int settingsBarX;
    private int settingsBarTop;
    private int settingsBarBottom;
    private int settingsBarTotal;
    private int settingsBarVisible;
    private boolean draggingSettingsBar;
    private final List<Object[]> settingsLabels = new ArrayList<>();
    private int settingsScroll = 0;
    private int settingsTitleY = 0;
    private String settingsTitle = "";
    private UserSettings.NotificationType editingType = UserSettings.NotificationType.DIRECT_MESSAGE;
    private final List<RightClick> rightClicks = new ArrayList<>();

    private static final int SETTINGS_WIDTH = 250;
    private static final int SETTINGS_STEP = 22;

    private int settingsTop(int rows) {
        return Math.max(26, (this.height - rows * SETTINGS_STEP) / 2 + 8);
    }

    private int settingsTopNoted(int rows) {
        return settingsTop(rows) + 12;
    }

    private void addListSearch(int y) {
        EditBox box = new EditBox(this.font, (this.width - SETTINGS_WIDTH) / 2, y, SETTINGS_WIDTH, 20, Component.literal("Search"));
        box.setMaxLength(32);
        box.setHint(Component.literal("Search..."));
        box.setValue(listSearch);
        box.setResponder(text -> {
            listSearch = text;
            settingsScroll = 0;
            searchTyping = true;
            rebuildAll();
        });
        addRenderableOnly(HomeStyle.field(box));
        addOurWidget(box);
        listSearchBox = box;
        if (searchTyping) {
            this.setFocused(box);
            box.setFocused(true);
        }
    }

    private <T> List<T> searched(List<T> all, java.util.function.Function<T, String> name) {
        String wanted = listSearch.toLowerCase(java.util.Locale.ROOT);
        List<T> found = new ArrayList<>();
        for (T each : all) {
            if (name.apply(each).toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
                found.add(each);
            }
        }
        found.sort((a, b) -> name.apply(a).compareToIgnoreCase(name.apply(b)));
        return found;
    }

    private int settingsListVisible() {
        return Math.max(4, Math.min(10, (this.height - 100) / SETTINGS_STEP));
    }

    private Button settingsButton(int y, String label, Runnable onLeft) {
        return settingsButton(y, label, onLeft, onLeft);
    }

    private Button settingsButton(int y, String label, Runnable onLeft, Runnable onRight) {
        return settingsButtonAt((this.width - SETTINGS_WIDTH) / 2, y, SETTINGS_WIDTH, label, onLeft, onRight);
    }

    private Button settingsButtonAt(int x, int y, int w, String label, Runnable onLeft, Runnable onRight) {
        Button button = Button.builder(Component.literal(label), b -> onLeft.run()).bounds(x, y, w, 20).build();
        if (onRight != null) {
            rightClicks.add(new RightClick(x, y, w, 20, onRight));
        }
        settingsButtons.add(button);
        this.addWidget(button);
        return button;
    }

    private Button settingsDropdownAt(int x, int y, int w, String name, String current, java.util.function.Supplier<List<Choice>> choices) {
        Button[] self = new Button[1];
        self[0] = settingsButtonAt(x, y, w, name + ": " + current, () -> openDropdown(choices.get(), self[0]), null);
        dropdownButtons.add(self[0]);
        return self[0];
    }

    private Button settingsDropdown(int y, String name, String current, java.util.function.Supplier<List<Choice>> choices) {
        return settingsDropdownAt((this.width - SETTINGS_WIDTH) / 2, y, SETTINGS_WIDTH, name, current, choices);
    }

    private void openDropdown(List<Choice> choices, Button anchor) {
        if (choices.isEmpty()) {
            return;
        }
        dropChoices = choices;
        dropOpen = true;
        dropX = anchor.getX();
        dropY = anchor.getY();
        dropW = anchor.getWidth();
        dropH = anchor.getHeight();
        int selectedIndex = 0;
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).selected()) {
                selectedIndex = i;
            }
        }
        dropScroll = Math.max(0, Math.min(selectedIndex - 3, Math.max(0, choices.size() - DROP_MAX)));
    }

    private void closeDropdown() {
        dropOpen = false;
        dropChoices = Compat.listOf();
    }

    private int[] dropRect() {
        int shown = Math.min(DROP_MAX, dropChoices.size());
        int widest = 0;
        for (Choice choice : dropChoices) {
            widest = Math.max(widest, this.font.width(choice.text()));
        }
        int w = Math.min(this.width - 8, Math.max(dropW, widest + 28));
        int x = Math.max(4, Math.min(dropX, this.width - w - 4));
        int h = shown * DROP_ROW + 4;
        int y = dropY + dropH + 1;
        if (y + h > this.height - 4) {
            y = Math.max(4, dropY - h - 1);
        }
        return new int[]{x, y, w, h};
    }

    private void drawDropdown(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!dropOpen) {
            return;
        }
        int[] r = dropRect();
        int shown = Math.min(DROP_MAX, dropChoices.size());
        HomeStyle.glass(g, r[0], r[1], r[2], r[3]);
        for (int i = 0; i < shown && dropScroll + i < dropChoices.size(); i++) {
            Choice choice = dropChoices.get(dropScroll + i);
            int ry = r[1] + 2 + i * DROP_ROW;
            boolean hover = mouseX >= r[0] + 1 && mouseX < r[0] + r[2] - 1 && mouseY >= ry && mouseY < ry + DROP_ROW;
            if (hover) {
                fillRounded(g, r[0] + 2, ry, r[2] - 4, DROP_ROW, 0x40FFFFFF);
            }
            if (choice.selected()) {
                g.fill(r[0] + 3, ry + 3, r[0] + 5, ry + DROP_ROW - 3, UI_ACCENT);
            }
            String text = this.font.plainSubstrByWidth(choice.text(), r[2] - 20);
            g.text(this.font, text, r[0] + 10, ry + (DROP_ROW - 8) / 2, choice.selected() || hover ? 0xFFFFFFFF : 0xFFC7CAD1, false);
        }
        if (dropChoices.size() > shown) {
            int trackH = r[3] - 4;
            int thumb = Math.max(8, trackH * shown / dropChoices.size());
            int thumbTop = r[1] + 2 + (trackH - thumb) * dropScroll / Math.max(1, dropChoices.size() - shown);
            g.fill(r[0] + r[2] - 4, r[1] + 2, r[0] + r[2] - 2, r[1] + 2 + trackH, 0x33FFFFFF);
            g.fill(r[0] + r[2] - 4, thumbTop, r[0] + r[2] - 2, thumbTop + thumb, 0xCCFFFFFF);
        }
    }

    private static String audienceTip(UserSettings.Audience audience) {
        switch (audience) {
            case EVERYONE: return "Anyone.";
            case FRIENDS_OF_FRIENDS: return "Only people who are friends with one of your friends.";
            case PARTY_MEMBERS: return "Only members of your guild.";
            case FRIENDS: return "Only your friends.";
            case NOBODY: return "Nobody.";
        }
        throw new IllegalStateException("Unhandled: " + (audience));
    }

    private List<Choice> audienceChoices(UserSettings.Audience current, UserSettings.Audience[] options, java.util.function.Consumer<UserSettings.Audience> set) {
        List<Choice> list = new ArrayList<>();
        for (UserSettings.Audience option : options) {
            list.add(opt(option.label(), audienceTip(option), option == current, () -> {
                set.accept(option);
                settingChanged();
            }));
        }
        return list;
    }

    private List<Choice> soundChoices(UserSettings.Sound current, boolean withDefault, java.util.function.Consumer<UserSettings.Sound> set) {
        List<Choice> list = new ArrayList<>();
        if (withDefault) {
            list.add(opt("Default", current == null, () -> set.accept(null)));
        }
        for (UserSettings.Sound option : UserSettings.Sound.values()) {
            list.add(opt(option.label(), option == current, () -> set.accept(option)));
        }
        return list;
    }

    private UserSettings settings() {
        return SocialService.get().settings();
    }

    private void settingChanged() {
        SocialService.get().saveSettings();
        rebuildAll();
    }

    private void goToSettingsPage(SettingsPage page) {
        closeDropdown();
        settingsPage = page;
        settingsScroll = 0;
        settingsDraft = "";
        listSearch = "";
        listSearchBox = null;
        searchTyping = true;
        if (page == SettingsPage.PARENTAL_EDIT) {
            parentalTarget = null;
            parentalTargetName = "";
            parentalDraft.clear();
            parentalPeople = Compat.listOf();
            SocialService.get().parentalControlledList(list -> {
                parentalPeople = list;
                rebuildAll();
            });
        } else if (page == SettingsPage.PARENTAL_APPROVALS) {
            parentalApprovals = Compat.listOf();
            SocialService.get().parentalPendingApprovals(list -> {
                parentalApprovals = list;
                rebuildAll();
            });
        }
        rebuildAll();
    }

    private static String presenceTip(caldoris.hearth.backend.SocialModels.Presence presence) {
        switch (presence) {
            case ONLINE: return "Friends see you as online. You get all your notifications.";
            case DO_NOT_DISTURB: return "Friends see Do Not Disturb. Hearth shows you no toasts, chat lines or sounds.";
            case OFFLINE: return "Friends see you as offline.";
        }
        throw new IllegalStateException("Unhandled: " + (presence));
    }

    private static String profanityTip(UserSettings.ProfanityLevel level) {
        switch (level) {
            case NONE: return "Nothing is filtered.";
            case MINIMUM: return "Slurs are filtered.";
            case MAXIMUM: return "Swears and slurs are filtered.";
        }
        throw new IllegalStateException("Unhandled: " + (level));
    }

    private void setChatStyle(boolean discord) {
        settings().discordChatStyle = discord;
        SocialService.get().saveSettings();
        rebuildAll();
    }

    private void settingsBack() {
        switch (settingsPage) {
            case NOTIFICATIONS:
            case MOD_HIDER: goToSettingsPage(SettingsPage.MAIN); break;
            case PARENTAL: openPartySettings(); break;
            case PARENTAL_EDIT:
            case PARENTAL_APPROVALS: goToSettingsPage(SettingsPage.PARENTAL); break;
            case BLOCKED: goToSettingsPage(SettingsPage.MAIN); break;
            case GROUP_MEMBERS:
            case GROUP_INVITE: goToSettingsPage(SettingsPage.GROUP); break;
            case SOUND_EDIT:
            case PEOPLE_SOUNDS: goToSettingsPage(SettingsPage.NOTIFICATIONS); break;
            case PERSON_SOUNDS: personBack.run(); break;
            case MENU: menuGoBack(); break;
            case REPORT:
            case GROUP:
            case PICK:
            case NEW_GROUP:
            case ICON: goToSettingsPage(SettingsPage.NONE); break;
            default: goToSettingsPage(SettingsPage.NONE); break;
        }
    }

    private void lockSettingsButton(Button button, ParentalControls.Control control) {
        if (button == null || SocialService.get().parentalLock(control) == null) {
            return;
        }
        button.active = false;
        button.setMessage(Component.literal(button.getMessage().getString() + " (locked)"));
        rightClicks.removeIf(rc -> rc.x() == button.getX() && rc.y() == button.getY());
    }

    private void parentalLoad(String name) {
        settingsNote = "Looking up " + name + "...";
        SocialService.get().parentalLoadTarget(name, (uuid, locks) -> {
            parentalTarget = uuid;
            parentalTargetName = name.trim();
            parentalDraft.clear();
            parentalDraft.putAll(locks);
            settingsDraft = "";
            parentalMessage("");
        }, this::parentalMessage);
    }

    private void parentalMessage(String message) {
        parentalNote = message;
        rebuildAll();
    }

    private String parentalNote = "";

    private void buildParentalPage(SocialService service) {
        switch (settingsPage) {
            case PARENTAL: {
                settingsTitle = "Parental controls";
                int y = settingsTop(3);
                settingsTitleY = y - 14;
                settingsButton(y, "Set a guild member's controls...", () -> goToSettingsPage(SettingsPage.PARENTAL_EDIT));
                y += SETTINGS_STEP;
                settingsButton(y, "Friend requests waiting for approval...", () -> goToSettingsPage(SettingsPage.PARENTAL_APPROVALS));
                y += SETTINGS_STEP;
                settingsButton(y, "Back", this::settingsBack);
            } break;
            case PARENTAL_EDIT: {
                ParentalControls.Control[] controls = java.util.Arrays.stream(ParentalControls.Control.values())
                        .filter(each -> Platform.get().hasModHider() || each != ParentalControls.Control.NO_MOD_HIDING)
                        .toArray(ParentalControls.Control[]::new);
                boolean loaded = parentalTarget != null;
                settingsTitle = loaded ? "Controls on " + parentalTargetName : "Set a player's controls";
                settingsNote = parentalNote;
                int visible = loaded ? Math.min(controls.length, settingsListVisible())
                        : Math.max(1, Math.min(parentalPeople.size(), settingsListVisible()));
                int total = loaded ? controls.length : parentalPeople.size();
                boolean scrolls = total > visible;
                int rows = 1 + visible + (scrolls ? 1 : 0) + (loaded ? 2 : 1);
                int y = settingsTopNoted(rows);
                settingsTitleY = y - 26;
                settingsScroll = clampScroll(settingsScroll, total, visible);
                int boxW = SETTINGS_WIDTH - 70;
                int x = (this.width - SETTINGS_WIDTH) / 2;
                EditBox box = new EditBox(this.font, x, y, boxW, 20, Component.literal("Player"));
                box.setMaxLength(32);
                box.setHint(Component.literal("Player name..."));
                box.setValue(settingsDraft);
                addRenderableOnly(caldoris.hearth.client.HomeStyle.field(box));
                addOurWidget(box);
                settingsBox = box;
                settingsButtonAt(x + boxW + 4, y, 66, "Load", () -> {
                    if (!box.getValue().trim().isEmpty()) {
                        parentalLoad(box.getValue());
                    }
                }, null);
                y += SETTINGS_STEP;
                if (loaded) {
                    for (int i = settingsScroll; i < settingsScroll + visible; i++) {
                        ParentalControls.Control control = controls[i];
                        String value = parentalDraft.get(control.key());
                        settingsDropdownAt(x, y, SETTINGS_WIDTH, control.label(), control.describe(value), () -> {
                            List<Choice> list = new ArrayList<>();
                            String now = parentalDraft.get(control.key());
                            list.add(opt(control.describe(null), now == null, () -> setDraftLock(control, null)));
                            for (String option : control.options()) {
                                list.add(opt(control.describe(option), option.equals(now), () -> setDraftLock(control, option)));
                            }
                            return list;
                        });
                        y += SETTINGS_STEP;
                    }
                    if (scrolls) {
                        y = addSettingsScroller(y, total, visible);
                    }
                    int half = (SETTINGS_WIDTH - 4) / 2;
                    settingsButtonAt(x, y, half, "Apply", () -> {
                        UUID target = parentalTarget;
                        service.parentalApply(target, new java.util.LinkedHashMap<>(parentalDraft),
                                () -> parentalMessage("Saved. It applies next time " + parentalTargetName + " is online."), this::parentalMessage);
                    }, null);
                    settingsButtonAt(x + half + 4, y, half, "Remove all", () -> {
                        UUID target = parentalTarget;
                        parentalDraft.clear();
                        service.parentalApply(target, new java.util.LinkedHashMap<>(),
                                () -> parentalMessage("All controls removed from " + parentalTargetName + "."), this::parentalMessage);
                    }, null);
                    y += SETTINGS_STEP;
                } else {
                    if (parentalPeople.isEmpty()) {
                        settingsNote = parentalNote.isEmpty() ? "Nobody has parental controls yet. Type a player's name above." : parentalNote;
                    } else {
                        for (int i = settingsScroll; i < settingsScroll + visible && i < parentalPeople.size(); i++) {
                            SocialService.ParentalPerson person = parentalPeople.get(i);
                            settingsButtonAt(x, y, SETTINGS_WIDTH, person.name() + " (has controls)", () -> parentalLoad(person.name()), null);
                            y += SETTINGS_STEP;
                        }
                        if (scrolls) {
                            y = addSettingsScroller(y, total, visible);
                        }
                    }
                }
                settingsButton(y, "Back", this::settingsBack);
            } break;
            case PARENTAL_APPROVALS: {
                settingsTitle = "Waiting for approval";
                settingsNote = parentalNote.isEmpty() ? (parentalApprovals.isEmpty() ? "Nothing is waiting." : "A controlled player wants to accept these friend requests.") : parentalNote;
                int visible = Math.max(1, Math.min(parentalApprovals.size(), settingsListVisible()));
                boolean scrolls = parentalApprovals.size() > visible;
                int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 1);
                settingsTitleY = y - 26;
                settingsScroll = clampScroll(settingsScroll, parentalApprovals.size(), visible);
                int x = (this.width - SETTINGS_WIDTH) / 2;
                int buttonW = 56;
                int textW = SETTINGS_WIDTH - 2 * buttonW - 12;
                for (int i = settingsScroll; i < settingsScroll + visible && i < parentalApprovals.size(); i++) {
                    caldoris.hearth.backend.SocialBackend.Approval approval = parentalApprovals.get(i);
                    settingsLabels.add(new Object[]{x + 2, y, approval.childName() + ("send".equals(approval.type()) ? " wants to add " : " wants to accept ")
                            + approval.otherName(), textW});
                    settingsButtonAt(x + textW + 4, y, buttonW, "Approve", () -> service.parentalAnswer(approval, true, () -> {
                        parentalNote = approval.otherName() + " approved for " + approval.childName() + ".";
                        goToSettingsPage(SettingsPage.PARENTAL_APPROVALS);
                    }, this::parentalMessage), null);
                    settingsButtonAt(x + textW + buttonW + 8, y, buttonW, "Deny", () -> service.parentalAnswer(approval, false, () -> {
                        parentalNote = approval.otherName() + " refused for " + approval.childName() + ".";
                        goToSettingsPage(SettingsPage.PARENTAL_APPROVALS);
                    }, this::parentalMessage), null);
                    y += SETTINGS_STEP;
                }
                if (scrolls) {
                    y = addSettingsScroller(y, parentalApprovals.size(), visible);
                }
                settingsButton(y, "Back", this::settingsBack);
            } break;
            default: { } break;
        }
    }

    //#hider
    private void buildModHiderPage(SocialService service) {
        caldoris.hearth.modtools.ModHider hider = caldoris.hearth.modtools.ModHider.get();
        int x = (this.width - SETTINGS_WIDTH) / 2;
        settingsTitle = "Mod Hider";
        List<caldoris.hearth.modtools.ModHider.Installed> mods = hider.installedMods();
        boolean hidingLocked = service.parentalLock(ParentalControls.Control.NO_MOD_HIDING) != null;
        boolean vanilla = hider.isLookVanilla();
        settingsNote = hidingLocked ? "Parental controls don't allow hiding mods."
                : !caldoris.hearth.hiding.HookCheck.healthy() ? "Hiding isn't working here: see /hearthhider"
                : vanilla ? "Looks like vanilla: no mods, no mod channels."
                : mods.isEmpty() ? "No other mods found." : "Servers can't see hidden mods (FML tag stays)";
        int visible = Math.max(1, Math.min(mods.size(), settingsListVisible() - 1));
        boolean scrolls = mods.size() > visible;
        int y = settingsTopNoted(visible + (scrolls ? 1 : 0) + 3);
        settingsTitleY = y - 26;
        Button vanillaButton = settingsButton(y, "Look like vanilla: " + (vanilla ? "On" : "Off"), () -> {
            hider.setLookVanilla(!hider.isLookVanilla());
            rebuildAll();
        });
        vanillaButton.active = !hidingLocked;
        y += SETTINGS_STEP + 4;
        settingsScroll = clampScroll(settingsScroll, mods.size(), visible);
        for (int i = settingsScroll; i < settingsScroll + visible && i < mods.size(); i++) {
            caldoris.hearth.modtools.ModHider.Installed mod = mods.get(i);
            int hideW = 70;
            settingsLabels.add(new Object[]{x + 2, y, mod.name(), SETTINGS_WIDTH - hideW - 8});
            Button hide = settingsButtonAt(x + SETTINGS_WIDTH - hideW, y, hideW,
                    vanilla || hider.isHidden(mod.id()) ? "Hidden" : "Visible", () -> {
                        hider.setHidden(mod.id(), !hider.isHidden(mod.id()));
                        rebuildAll();
                    }, null);
            hide.active = !hidingLocked && !vanilla;
            y += SETTINGS_STEP;
        }
        if (scrolls) {
            y = addSettingsScroller(y, mods.size(), visible);
        }
        int half = (SETTINGS_WIDTH - 4) / 2;
        Button hideAll = settingsButtonAt(x, y, half, "Hide all", () -> {
            hider.setAllHidden(true);
            rebuildAll();
        }, null);
        Button showAll = settingsButtonAt(x + half + 4, y, half, "Show all", () -> {
            hider.setAllHidden(false);
            rebuildAll();
        }, null);
        hideAll.active = !hidingLocked && !vanilla;
        showAll.active = !hidingLocked && !vanilla;
        y += SETTINGS_STEP;
        settingsButton(y, "Back", this::settingsBack);
    }
    //#end

    private void setDraftLock(ParentalControls.Control control, String value) {
        if (value == null) {
            parentalDraft.remove(control.key());
        } else {
            parentalDraft.put(control.key(), value);
        }
        rebuildAll();
    }

    private int addSettingsScroller(int y, int total, int visible) {
        settingsBarTotal = total;
        settingsBarVisible = visible;
        settingsBarX = (this.width + SETTINGS_WIDTH) / 2 + 6;
        settingsBarTop = y - visible * SETTINGS_STEP;
        settingsBarBottom = y - (SETTINGS_STEP - 20);
        return y;
    }

    private void scrollSettingsToMouse(double mouseY) {
        int trackH = Math.max(1, settingsBarBottom - settingsBarTop);
        int thumb = Math.max(10, trackH * settingsBarVisible / Math.max(1, settingsBarTotal));
        int travel = Math.max(1, trackH - thumb);
        int maxScroll = Math.max(0, settingsBarTotal - settingsBarVisible);
        double handleTop = Math.max(0, Math.min(travel, mouseY - thumb / 2.0 - settingsBarTop));
        int wanted = (int) Math.round(handleTop / travel * maxScroll);
        if (wanted != settingsScroll) {
            settingsScroll = wanted;
            rebuildAll();
        }
    }

    private void drawSettingsBar(GuiGraphicsExtractor graphics) {
        if (settingsBarTotal <= settingsBarVisible) {
            return;
        }
        int trackH = Math.max(1, settingsBarBottom - settingsBarTop);
        int thumb = Math.max(10, trackH * settingsBarVisible / settingsBarTotal);
        int maxScroll = Math.max(1, settingsBarTotal - settingsBarVisible);
        int thumbTop = settingsBarTop + (trackH - thumb) * settingsScroll / maxScroll;
        graphics.fill(settingsBarX, settingsBarTop, settingsBarX + 2, settingsBarBottom, 0x44FFFFFF);
        graphics.fill(settingsBarX, thumbTop, settingsBarX + 2, thumbTop + thumb, 0xCCFFFFFF);
    }

    private void previewSound(UserSettings.NotificationType type, UserSettings.Sound sound) {
        NotificationSounds.play(sound, settings().pitchFor(type), settings().volumeFor(type) * settings().masterVolume);
    }

    private void buildSettingsPage() {
        SocialService service = SocialService.get();
        UserSettings st = settings();
        rightClicks.clear();
        settingsButtons.clear();
        dropdownButtons.clear();
        settingsLabels.clear();
        settingsBarTotal = 0;
        settingsBarVisible = 0;
        settingsBox = null;
        settingsNote = "";
        switch (settingsPage) {
            case MAIN: {
                settingsTitle = "Settings";
                if (service.updateAvailable()) {
                    settingsNote = "A newer version of Hearth is out - please update.";
                }
                int columnWidth = Math.min(200, (this.width - 28) / 2);
                int left = this.width / 2 - columnWidth - 2;
                int right = this.width / 2 + 2;
                int y = settingsTop(8);
                settingsTitleY = y - 14;

                Runnable toNotifications = () -> goToSettingsPage(SettingsPage.NOTIFICATIONS);
                if (Platform.get().hasModHider()) {
                    settingsButton(y, "Notifications & sounds...", toNotifications);
                    y += SETTINGS_STEP;
                } else {
                    settingsButtonAt(right, y, columnWidth, "Notifications & sounds...", toNotifications, toNotifications);
                }

                Button statusButton = settingsDropdownAt(left, y, columnWidth, "Status", service.localPresence().display(), () -> {
                    List<Choice> list = new ArrayList<>();
                    for (caldoris.hearth.backend.SocialModels.Presence option : caldoris.hearth.backend.SocialModels.Presence.values()) {
                        if (service.presenceAllowed(option)) {
                            list.add(opt(option.display(), presenceTip(option), option == service.localPresence(),
                                    () -> service.choosePresence(option, presence -> rebuildAll())));
                        }
                    }
                    return list;
                });
                //#hider
                Runnable toMods = () -> goToSettingsPage(SettingsPage.MOD_HIDER);
                settingsButtonAt(right, y, columnWidth, "Mod Hider...", toMods, toMods);
                //#end
                y += SETTINGS_STEP;

                settingsDropdownAt(left, y, columnWidth, "Friend requests", st.friendRequests.label(),
                        () -> audienceChoices(settings().friendRequests, UserSettings.Audience.FOR_FRIEND_REQUESTS, value -> settings().friendRequests = value));
                settingsDropdownAt(right, y, columnWidth, "Messages", st.messages.label(),
                        () -> audienceChoices(settings().messages, UserSettings.Audience.FOR_MESSAGES_AND_INVITES, value -> settings().messages = value));
                y += SETTINGS_STEP;

                settingsDropdownAt(left, y, columnWidth, "Guild invites", st.partyInvites.label(),
                        () -> audienceChoices(settings().partyInvites, UserSettings.Audience.FOR_MESSAGES_AND_INVITES, value -> settings().partyInvites = value));
                settingsDropdownAt(right, y, columnWidth, "Game invites", st.gameInvites.label(),
                        () -> audienceChoices(settings().gameInvites, UserSettings.Audience.FOR_MESSAGES_AND_INVITES, value -> settings().gameInvites = value));
                y += SETTINGS_STEP;

                Button profanityButton = settingsDropdownAt(left, y, columnWidth, "Profanity filter", st.profanity.label(), () -> {
                    List<Choice> list = new ArrayList<>();
                    for (UserSettings.ProfanityLevel option : UserSettings.ProfanityLevel.values()) {
                        list.add(opt(option.label(), profanityTip(option), option == settings().profanity, () -> {
                            settings().profanity = option;
                            settingChanged();
                        }));
                    }
                    return list;
                });
                Runnable toggleJoin = () -> {
                    service.setAllowJoinWithoutInvite(!settings().allowJoinWithoutInvite);
                    rebuildAll();
                };
                settingsButtonAt(right, y, columnWidth, "Join without invite: " + (st.allowJoinWithoutInvite ? "Yes" : "No"), toggleJoin, toggleJoin);
                y += SETTINGS_STEP;

                Runnable askPurge = () -> openConfirm("Purge everything?",
                        Compat.listOf("This unfriends everyone, deletes every message you've sent,",
                                "leaves your guild, and cancels your requests and invites.",
                                "Your settings and skin library are kept. This can't be undone."),
                        () -> {
                            settingsPage = SettingsPage.NONE;
                            chatTarget = ChatTarget.NONE;
                            chatFriendUuid = null;
                            service.purgeEverything(this::rebuildAll);
                        });
                Button purgeButton = settingsButtonAt(left, y, columnWidth, "Purge...", askPurge, askPurge);
                settingsDropdownAt(right, y, columnWidth, "Style", settings().discordChatStyle ? "Discord" : "Bubbles", () -> Compat.listOf(
                        opt("Discord", "Everything on the left with no bubbles, like Discord.", settings().discordChatStyle, () -> setChatStyle(true)),
                        opt("Bubbles", "Chat bubbles, with your own messages on the right.", !settings().discordChatStyle, () -> setChatStyle(false))));
                y += SETTINGS_STEP;

                Runnable toBlocked = () -> goToSettingsPage(SettingsPage.BLOCKED);
                settingsButtonAt(left, y, columnWidth, "Blocked players...", toBlocked, toBlocked);
                Runnable toggleLastOnline = () -> {
                    service.setShowLastOnline(!settings().showLastOnline);
                    rebuildAll();
                };
                Button lastOnlineButton = settingsButtonAt(right, y, columnWidth, "Show last online: " + (st.showLastOnline ? "Yes" : "No"), toggleLastOnline, toggleLastOnline);
                y += SETTINGS_STEP;

                settingsButton(y, "Done", () -> goToSettingsPage(SettingsPage.NONE));

                lockSettingsButton(lastOnlineButton, ParentalControls.Control.NO_HIDING_LAST_ONLINE);
                lockSettingsButton(profanityButton, ParentalControls.Control.PROFANITY);
                lockSettingsButton(purgeButton, ParentalControls.Control.NO_PURGE);
                if (service.parentalLock(ParentalControls.Control.NO_OFFLINE) != null
                        && service.parentalLock(ParentalControls.Control.NO_DND) != null) {
                    statusButton.active = false;
                }
            } break;
            case PARENTAL:
            case PARENTAL_EDIT:
            case PARENTAL_APPROVALS: buildParentalPage(service); break;
            case BLOCKED: buildBlockedPage(service); break;
            case REPORT: buildReportPage(service); break;
            case GROUP:
            case GROUP_MEMBERS:
            case GROUP_INVITE: buildGroupPages(service); break;
            case MENU: buildMenuPage(); break;
            case PICK: buildPickPage(); break;
            case NEW_GROUP: buildNewGroupPage(); break;
            case ICON: buildIconPage(); break;
            //#hider
            case MOD_HIDER: buildModHiderPage(service); break;
            //#end
            case NOTIFICATIONS: buildNotificationsPage(st); break;
            case SOUND_EDIT: buildNotificationPage(st); break;
            case PERSON_SOUNDS: buildPersonPage(st); break;
            case PEOPLE_SOUNDS: {
                settingsTitle = "Specific people";
                List<Person> people = new ArrayList<>();
                for (UserRecord friend : service.friendsSnapshot()) {
                    people.add(new Person(friend.uuid(), friend.username()));
                }
                for (SocialService.OtherChat chat : service.otherChats()) {
                    people.add(new Person(chat.uuid(), chat.name()));
                }
                int visible = Math.max(1, Math.min(Math.min(people.size(), 8), settingsListVisible() - 1));
                List<Person> shown = searched(people, Person::name);
                boolean scrolls = shown.size() > visible;
                settingsScroll = clampScroll(settingsScroll, shown.size(), visible);
                int y = settingsTop(visible + (scrolls ? 1 : 0) + 2);
                settingsTitleY = y - 14;
                if (people.isEmpty()) {
                    settingsTitle = "Specific people - no friends or chats yet";
                }
                addListSearch(y);
                y += SETTINGS_STEP;
                for (int i = settingsScroll; i < Math.min(shown.size(), settingsScroll + visible); i++) {
                    Person person = shown.get(i);
                    boolean custom = false;
                    for (UserSettings.NotificationType type : UserSettings.PER_PERSON) {
                        custom |= st.personStyle(person.uuid(), type) != null;
                    }
                    Runnable open = () -> openPersonSounds(person.uuid(), person.name(), () -> goToSettingsPage(SettingsPage.PEOPLE_SOUNDS));
                    settingsButton(y, person.name() + ": " + (custom ? "Custom" : "Default"), open);
                    y += SETTINGS_STEP;
                }
                if (scrolls) {
                    y = addSettingsScroller(y, shown.size(), visible);
                }
                settingsButton(y, "Back", this::settingsBack);
            } break;
            default: {
            } break;
        }
    }

    private static final int UI_ROW = HomeStyle.ROW;
    private static final int UI_BUTTON = HomeStyle.HOVER;
    private static final int UI_ACCENT = HomeStyle.ACCENT;
    private static final int UI_DANGER = HomeStyle.DANGER;
    private static final int UI_TEXT = HomeStyle.TEXT;
    private static final int UI_MUTED = HomeStyle.MUTED;
    private static final int UI_DISABLED = HomeStyle.DISABLED;

    private static final String[] NOTIFY_TABS = {"Chats", "Friends", "Guild", "Other"};
    private static final UserSettings.NotificationType[][] NOTIFY_GROUPS = {
            {UserSettings.NotificationType.DIRECT_MESSAGE, UserSettings.NotificationType.PARTY_MESSAGE, UserSettings.NotificationType.GROUP_MESSAGE},
            {UserSettings.NotificationType.FRIEND_REQUEST, UserSettings.NotificationType.FRIEND_ACCEPTED, UserSettings.NotificationType.FRIEND_ONLINE},
            {UserSettings.NotificationType.PARTY_INVITE,
                    UserSettings.NotificationType.PARTY_MEMBER_JOINED, UserSettings.NotificationType.PARTY_MEMBER_LEFT,
                    UserSettings.NotificationType.PARTY_SETTINGS_CHANGED},
            {UserSettings.NotificationType.GAME_INVITE, UserSettings.NotificationType.PARENT_APPROVAL}};
    private int notifyTab;

    private static String percent(float value) {
        return Math.round(value * 100) + "%";
    }

    private List<Choice> steps(int from, float current, java.util.function.Consumer<Float> set) {
        List<Choice> list = new ArrayList<>();
        for (int quarter = from; quarter <= 8; quarter++) {
            float value = quarter / 4.0F;
            list.add(opt(percent(value), Math.abs(value - current) < 0.05F, () -> set.accept(value)));
        }
        return list;
    }

    private void buildNotificationsPage(UserSettings st) {
        settingsTitle = "Notifications & sounds";
        boolean mayMute = SocialService.get().mayMuteChats();
        boolean parent = SocialService.get().isParent();
        UserSettings.NotificationType[] types = java.util.Arrays.stream(NOTIFY_GROUPS[notifyTab])
                .filter(each -> parent || each != UserSettings.NotificationType.PARENT_APPROVAL)
                .toArray(UserSettings.NotificationType[]::new);
        int y = settingsTop(types.length + 5);
        settingsTitleY = y - 14;
        int left = (this.width - SETTINGS_WIDTH) / 2;
        int half = (SETTINGS_WIDTH - 4) / 2;
        settingsDropdownAt(left, y, half, "Volume", percent(st.masterVolume), () -> steps(1, settings().masterVolume, value -> {
            settings().masterVolume = value;
            previewSound(UserSettings.NotificationType.DIRECT_MESSAGE, settings().soundFor(UserSettings.NotificationType.DIRECT_MESSAGE));
            settingChanged();
        }));
        settingsDropdownAt(left + half + 4, y, half, "Quick set", "Choose", this::presetChoices);
        y += SETTINGS_STEP;
        int tabW = (SETTINGS_WIDTH - 12) / 4;
        for (int i = 0; i < NOTIFY_TABS.length; i++) {
            final int tab = i;
            Runnable open = () -> {
                notifyTab = tab;
                rebuildAll();
            };
            settingsButtonAt(left + i * (tabW + 4), y, tabW, i == notifyTab ? NOTIFY_TABS[i] + " " : NOTIFY_TABS[i], open, open);
        }
        y += SETTINGS_STEP;
        for (UserSettings.NotificationType type : types) {
            boolean on = st.notificationEnabled(type);
            String summary = !on ? "Muted" : st.soundOn(type) ? st.soundFor(type).label() : "Silent";
            Runnable edit = () -> {
                editingType = type;
                goToSettingsPage(SettingsPage.SOUND_EDIT);
            };
            settingsButtonAt(left, y, SETTINGS_WIDTH - 34, type.label() + ": " + summary, edit, edit);
            Runnable flip = () -> {
                settings().setNotificationEnabled(type, !settings().notificationEnabled(type));
                settingChanged();
            };
            Button toggle = settingsButtonAt(left + SETTINGS_WIDTH - 30, y, 30, on ? "On" : "Off", flip, flip);
            toggle.active = mayMute || !on;
            y += SETTINGS_STEP;
        }
        settingsButton(y, "Specific people...", () -> goToSettingsPage(SettingsPage.PEOPLE_SOUNDS));
        y += SETTINGS_STEP;
        settingsButton(y, "Back", this::settingsBack);
    }

    private List<Choice> presetChoices() {
        List<Choice> list = new ArrayList<>();
        list.add(opt("Everything", false, () -> preset(true, true, false)));
        list.add(opt("Messages only", false, () -> preset(false, true, false)));
        if (SocialService.get().mayMuteChats()) {
            list.add(opt("No sounds", false, () -> preset(true, false, false)));
            list.add(opt("Nothing", false, () -> preset(false, false, true)));
        }
        return list;
    }

    private void preset(boolean all, boolean sounds, boolean nothing) {
        for (int group = 0; group < NOTIFY_GROUPS.length; group++) {
            for (UserSettings.NotificationType type : NOTIFY_GROUPS[group]) {
                boolean wanted = !nothing && (all || group == 0 || type == UserSettings.NotificationType.PARENT_APPROVAL
                        || !SocialService.get().mayMuteChats());
                settings().setNotificationEnabled(type, wanted);
                settings().setSoundOn(type, sounds || nothing);
            }
        }
        settingChanged();
    }

    private void buildNotificationPage(UserSettings st) {
        UserSettings.NotificationType type = editingType;
        boolean mayMute = SocialService.get().mayMuteChats();
        settingsTitle = type.label();
        int y = settingsTop(9);
        settingsTitleY = y - 14;
        settingsDropdown(y, "Show as", st.displayFor(type).label(), () -> {
            List<Choice> list = new ArrayList<>();
            for (UserSettings.Display display : UserSettings.Display.values()) {
                if (display != UserSettings.Display.NONE || SocialService.get().mayMuteChats()) {
                    list.add(opt(display.label(), display == settings().displayFor(type), () -> {
                        settings().setDisplay(type, display);
                        settingChanged();
                    }));
                }
            }
            return list;
        });
        y += SETTINGS_STEP;
        Runnable flipSound = () -> {
            settings().setSoundOn(type, !settings().soundOn(type));
            settingChanged();
        };
        settingsButton(y, "Play a sound: " + (st.soundOn(type) ? "Yes" : "No"), flipSound).active = mayMute || !st.soundOn(type);
        y += SETTINGS_STEP;
        settingsDropdown(y, "Sound", st.soundFor(type).label(), () -> soundChoices(settings().soundFor(type), false, value -> {
            settings().setSound(type, value);
            previewSound(type, value);
            settingChanged();
        }));
        y += SETTINGS_STEP;
        settingsDropdown(y, "Pitch", percent(st.pitchFor(type)), () -> steps(2, settings().pitchFor(type), value -> {
            settings().setPitch(type, value);
            previewSound(type, settings().soundFor(type));
            settingChanged();
        }));
        y += SETTINGS_STEP;
        settingsDropdown(y, "Volume", percent(st.volumeFor(type)), () -> steps(1, settings().volumeFor(type), value -> {
            settings().setVolume(type, value);
            previewSound(type, settings().soundFor(type));
            settingChanged();
        }));
        y += SETTINGS_STEP;
        Runnable flipDnd = () -> {
            settings().setThroughDnd(type, !settings().throughDnd(type));
            settingChanged();
        };
        settingsButton(y, "Through Do Not Disturb: " + (st.throughDnd(type) ? "Yes" : "No"), flipDnd);
        y += SETTINGS_STEP;
        settingsButton(y, "Try it", () -> SocialService.get().previewNotification(type, null));
        y += SETTINGS_STEP;
        settingsButton(y, "Use this style for all", () -> {
            settings().copyToAll(type);
            settingChanged();
        });
        y += SETTINGS_STEP;
        settingsButton(y, "Back", this::settingsBack);
    }

    private UUID personUuid;
    private String personName = "";
    private Runnable personBack = () -> {
    };
    private UserSettings.NotificationType personType = UserSettings.NotificationType.DIRECT_MESSAGE;

    private void openPersonSounds(UUID uuid, String name, Runnable back) {
        personUuid = uuid;
        personName = name;
        personBack = back;
        personType = null;
        goToSettingsPage(SettingsPage.PERSON_SOUNDS);
    }

    private void buildPersonPage(UserSettings st) {
        UUID person = personUuid;
        UserSettings.NotificationType[] kinds = personType == null ? UserSettings.PER_PERSON
                : new UserSettings.NotificationType[]{personType};
        List<UserSettings.Style> styles = new ArrayList<>();
        for (UserSettings.NotificationType kind : kinds) {
            UserSettings.Style own = st.personStyle(person, kind);
            if (own != null) {
                styles.add(own);
            }
        }
        UserSettings.Style style = styles.size() == kinds.length ? styles.get(0) : null;
        java.util.function.Consumer<java.util.function.Consumer<UserSettings.Style>> edit = change -> {
            styles.forEach(change);
            settingChanged();
        };
        boolean mayMute = SocialService.get().mayMuteChats();
        settingsTitle = personName + " - notifications & sounds";
        int y = settingsTop(style == null ? 3 : 6);
        settingsTitleY = y - 14;
        int width = Math.min(this.width - 40, SETTINGS_WIDTH + 80);
        int half = (width - 4) / 2;
        int left = (this.width - width) / 2;
        int right = left + half + 4;
        settingsDropdownAt(left, y, half, "For", personType == null ? "Everything" : personType.label(), () -> {
            List<Choice> list = new ArrayList<>();
            list.add(opt("Everything", personType == null, () -> {
                personType = null;
                rebuildAll();
            }));
            for (UserSettings.NotificationType each : UserSettings.PER_PERSON) {
                list.add(opt(each.label(), each == personType, () -> {
                    personType = each;
                    rebuildAll();
                }));
            }
            return list;
        });
        Runnable custom = () -> {
            for (UserSettings.NotificationType kind : kinds) {
                if (style == null && settings().personStyle(person, kind) != null) {
                    continue;
                }
                settings().setPersonCustom(person, kind, style == null);
            }
            settingChanged();
        };
        settingsButtonAt(right, y, half, "Customize: " + (style == null ? "No" : "Yes"), custom, custom);
        y += SETTINGS_STEP;
        if (style != null) {
            Runnable notify = () -> {
                boolean wanted = !style.notify;
                edit.accept(each -> each.notify = wanted);
            };
            settingsButtonAt(left, y, half, "Notify me: " + (style.notify ? "Yes" : "No"), notify, notify).active = mayMute || !style.notify;
            settingsDropdownAt(right, y, half, "Show as", style.display.label(), () -> {
                List<Choice> list = new ArrayList<>();
                for (UserSettings.Display display : UserSettings.Display.values()) {
                    if (display != UserSettings.Display.NONE || SocialService.get().mayMuteChats()) {
                        list.add(opt(display.label(), display == style.display, () -> {
                            edit.accept(each -> each.display = display);
                        }));
                    }
                }
                return list;
            });
            y += SETTINGS_STEP;
            Runnable flipSound = () -> {
                boolean wanted = !style.soundOn;
                edit.accept(each -> each.soundOn = wanted);
            };
            settingsButtonAt(left, y, half, "Play a sound: " + (style.soundOn ? "Yes" : "No"), flipSound, flipSound).active = mayMute || !style.soundOn;
            settingsDropdownAt(right, y, half, "Sound", style.sound.label(), () -> soundChoices(style.sound, false, value -> {
                NotificationSounds.play(value, style.pitch, style.volume * settings().masterVolume);
                edit.accept(each -> each.sound = value);
            }));
            y += SETTINGS_STEP;
            settingsDropdownAt(left, y, half, "Pitch", percent(style.pitch), () -> steps(2, style.pitch, value -> {
                NotificationSounds.play(style.sound, value, style.volume * settings().masterVolume);
                edit.accept(each -> each.pitch = value);
            }));
            settingsDropdownAt(right, y, half, "Volume", percent(style.volume), () -> steps(1, style.volume, value -> {
                NotificationSounds.play(style.sound, style.pitch, value * settings().masterVolume);
                edit.accept(each -> each.volume = value);
            }));
            y += SETTINGS_STEP;
            Runnable dnd = () -> {
                boolean wanted = !style.throughDnd;
                edit.accept(each -> each.throughDnd = wanted);
            };
            settingsButtonAt(left, y, half, "Through DND: " + (style.throughDnd ? "Yes" : "No"), dnd, dnd);
            Runnable test = () -> SocialService.get().previewNotification(kinds[0], person);
            settingsButtonAt(right, y, half, "Try it", test, test);
            y += SETTINGS_STEP;
        }
        settingsButton(y, "Back", this::settingsBack);
    }

    private void drawSettingsText(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, settingsTitle, (this.width - this.font.width(settingsTitle)) / 2, settingsTitleY, UI_ACCENT, false);
        if (!settingsNote.isEmpty()) {
            String note = this.font.plainSubstrByWidth(settingsNote, SETTINGS_WIDTH + 40);
            graphics.text(this.font, note, (this.width - this.font.width(note)) / 2, settingsTitleY + 12, UI_MUTED, false);
        }
        for (Object[] label : settingsLabels) {
            String text = this.font.plainSubstrByWidth((String) label[2], (Integer) label[3]);
            graphics.text(this.font, text, (Integer) label[0], (Integer) label[1] + 6, UI_TEXT, false);
        }
        drawSettingsButtons(graphics, dropOpen ? -1000 : mouseX, dropOpen ? -1000 : mouseY);
        drawSettingsBar(graphics);
        drawDropdown(graphics, mouseX, mouseY);
        if (mouseX > -500) {
            drawSettingTip(graphics, mouseX, mouseY);
        }
    }

    private void drawSettingsPanel(GuiGraphicsExtractor graphics) {
        int left = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (Button button : settingsButtons) {
            left = Math.min(left, button.getX());
            right = Math.max(right, button.getX() + button.getWidth());
            bottom = Math.max(bottom, button.getY() + button.getHeight());
        }
        if (settingsBox != null) {
            left = Math.min(left, settingsBox.getX());
            right = Math.max(right, settingsBox.getX() + settingsBox.getWidth());
            bottom = Math.max(bottom, settingsBox.getY() + settingsBox.getHeight());
        }
        for (Object[] label : settingsLabels) {
            left = Math.min(left, (Integer) label[0]);
            bottom = Math.max(bottom, (Integer) label[1] + 14);
        }
        int center = this.width / 2;
        int titleHalf = Math.max(this.font.width(settingsTitle), settingsNote.isEmpty() ? 0 : Math.min(this.font.width(settingsNote), SETTINGS_WIDTH + 40)) / 2;
        if (left == Integer.MAX_VALUE) {
            left = center - SETTINGS_WIDTH / 2;
            right = center + SETTINGS_WIDTH / 2;
            bottom = settingsTitleY + 40;
        }
        left = Math.min(left, center - titleHalf);
        right = Math.max(right, center + titleHalf);
        if (settingsBarTotal > settingsBarVisible) {
            right = Math.max(right, settingsBarX + 4);
        }
        int x = Math.max(2, left - 14);
        int w = Math.min(this.width - 4, right + 14) - x;
        int top = Math.max(2, settingsTitleY - 12);
        int h = Math.min(this.height - 2, bottom + 12) - top;
        graphics.fill(0, 0, this.width, this.height, 0x88000000);
        HomeStyle.glass(graphics, x, top, w, h);
        int headerBottom = settingsTitleY + (settingsNote.isEmpty() ? 12 : 24);
        graphics.fill(x + 8, headerBottom, x + w - 8, headerBottom + 1, HomeStyle.DIVIDER);
    }

    private static final long TIP_DELAY_MS = 400L;
    private static final java.util.Map<String, String> TIPS = new java.util.HashMap<>();
    private String tipKey;
    private long tipSince;

    static {
        TIPS.put("Notifications & sounds", "What Hearth tells you about, where it appears and how it sounds.");
        TIPS.put("Quick set", "Switch many things at once.");
        TIPS.put("Show as", "Automatic: messages go to the chat in game, everything else is a popup. In menus, chat lines become popups.");
        TIPS.put("Play a sound", "Whether this makes a sound.");
        TIPS.put("Through Do Not Disturb", "Yes: this still reaches you while Do Not Disturb is on.");
        TIPS.put("Try it", "Shows an example exactly as set up above.");
        TIPS.put("Use this style for all", "Copies where it appears and how it sounds to every kind of notification.");
        TIPS.put("Status", "Your online status, shown to your friends.");
        //#hider
        TIPS.put("Mod Hider", "Hide mods from the servers you join, or make the game look like plain vanilla Minecraft.");
        //#end
        TIPS.put("Friend requests", "Who is allowed to send you friend requests.");
        TIPS.put("Messages", "Who is allowed to send you direct messages.");
        TIPS.put("Guild invites", "Who is allowed to invite you to a guild.");
        TIPS.put("Game invites", "Who is allowed to invite you to join their game.");
        TIPS.put("Profanity filter", "How much bad language is filtered out of the chats you read.");
        TIPS.put("Join without invite", "Yes: when you host something joinable, friends can see it and join without an invite. No: they can only join through an invite.");
        TIPS.put("Purge", "Unfriends everyone, deletes every message you've sent, leaves your guild and cancels your requests and invites. Your settings and skin library are kept. It can't be undone, and you'll be asked to confirm first.");
        TIPS.put("Style", "How chats look: Discord (everything on the left, no bubbles) or Bubbles (your messages on the right).");
        TIPS.put("Blocked players", "See the players you've blocked and unblock them.");
        TIPS.put("Open Chat", "Open your private chat with this player.");
        TIPS.put("Mute messages", "No popup, chat line or sound for direct messages from this player. Unread counts still show.");
        TIPS.put("Unmute messages", "Be told about this player's direct messages again.");
        TIPS.put("Add Friend", "Send this player a friend request.");
        TIPS.put("Unfriend", "Remove this player from your friends.");
        TIPS.put("Invite to Game", "Invite this friend to join the server you're on.");
        TIPS.put("Join Game", "Join the server this friend is playing on.");
        TIPS.put("Invite to Guild", "Invite this player to your guild.");
        TIPS.put("Invite to Group Chat", "Invite this friend to one of your group chats.");
        TIPS.put("Invite a friend", "Invite one of your friends.");
        TIPS.put("Remove parent permissions", "This admin can no longer set parental controls or answer approvals. They stay an admin.");
        TIPS.put("Give parent permissions", "Let this admin set parental controls and answer approvals again.");
        TIPS.put("Make Guild Leader", "Make this member the leader of the guild.");
        TIPS.put("Make Group Leader", "Make this member the leader of the group chat.");
        TIPS.put("Make Admin", "Give this member admin rights in the guild.");
        TIPS.put("Remove Admin", "Take away this member's admin rights.");
        TIPS.put("Kick from Guild", "Remove this member from the guild.");
        TIPS.put("Remove from Group", "Remove this member from the group chat.");
        TIPS.put("Leave Guild", "Leave the guild. You'll be asked to confirm first.");
        TIPS.put("Leave Group", "Leave this group chat. You'll be asked to confirm first.");
        TIPS.put("Block", "Block this player: no messages or requests from them.");
        TIPS.put("Unblock", "Let this player contact you again.");
        TIPS.put("Report", "Report this player for breaking the rules.");
        TIPS.put("Parental Controls", "Lock settings for this guild member so they can't change them.");
        TIPS.put("Name, Icon & Color", "Change the name, icon letters and color.");
        TIPS.put("Icon & Color", "Change the icon letters and color.");
        TIPS.put("Who can invite", "Choose who in the guild is allowed to send invites.");
        TIPS.put("Show last online", "Yes: friends and your guild or group members can see how long ago you were last online (or when you started appearing offline). No: nothing is shown about it. Where you are playing is a separate thing: a server address is only shown to friends when Join without invite is Yes.");
        TIPS.put("Done", "Close Settings.");
        TIPS.put("Specific people", "Give one person their own notifications and sounds.");
        TIPS.put("Sound", "The sound played for this notification. Picking one plays a preview.");
        TIPS.put("Pitch", "How high or low the sound plays. 1.0 is normal.");
        TIPS.put("Volume", "How loud the sound is. 100% is normal; it goes up to 200%.");
        TIPS.put("Look like vanilla", "Hides every mod, makes the game announce itself as plain vanilla Minecraft and sends no mod channels at all. Servers that require mods will refuse you. Your own picks below come back when you turn it off.");
        TIPS.put("Hide all", "Hide every mod in the list from servers.");
        TIPS.put("Show all", "Stop hiding every mod in the list.");
        TIPS.put("Include their recent messages", "Yes: the report includes the player's recent messages to you, so the moderators can see what happened.");
        TIPS.put("Send report", "Sends this report.");
        TIPS.put("Add a friend", "Invite one of your friends to this group.");
        TIPS.put("Leave group", "Leave this group chat. You'll be asked to confirm first.");
        TIPS.put("Color", "The color used for this icon. Click to go to the next one, right-click for the previous one.");
        TIPS.put("Set a guild member's controls", "Lock settings for a guild member so they can't change them. They apply the next time that player is online.");
        TIPS.put("Friend requests waiting for approval", "Friend requests that need a parent's approval before the player can send or accept them.");
        TIPS.put("Load", "Look up this player's current controls.");
        TIPS.put("Apply", "Save these controls for the player. They apply the next time that player is online.");
        TIPS.put("Remove all", "Take every control off this player.");
        TIPS.put("Approve", "Let this friend request go ahead.");
        TIPS.put("Deny", "Turn this friend request down.");
    }

    private static String notificationTip(UserSettings.NotificationType type) {
        switch (type) {
            case DIRECT_MESSAGE: return "When a friend or another player sends you a direct message.";
            case PARTY_MESSAGE: return "When someone writes in your guild chat.";
            case GROUP_MESSAGE: return "When someone writes in one of your group chats.";
            case FRIEND_REQUEST: return "When someone sends you a friend request.";
            case FRIEND_ACCEPTED: return "When someone accepts a friend request you sent.";
            case PARTY_INVITE: return "When someone invites you to a guild.";
            case GAME_INVITE: return "When someone invites you to join their game.";
            case FRIEND_ONLINE: return "When one of your friends comes online.";
            case PARTY_MEMBER_JOINED: return "When a new player joins your guild.";
            case PARTY_MEMBER_LEFT: return "When a player leaves your guild or is removed from it.";
            case PARENT_APPROVAL: return "When a player needs a parent to approve a friend request (for parents).";
            case PARTY_SETTINGS_CHANGED: return "When the guild leader changes the guild's settings.";
        }
        throw new IllegalStateException("Unhandled: " + (type));
    }

    private static String parentalTip(ParentalControls.Control control) {
        switch (control) {
            case PROFANITY: return "Locks this player's profanity filter to a level they can't change.";
            case NO_OFFLINE: return "Stops this player from going Offline.";
            case NO_DND: return "Stops this player from using Do Not Disturb.";
            case NO_PURGE: return "Stops this player from using Purge.";
            case NO_MOD_HIDING: return "Stops this player from hiding mods from servers.";
            case NO_MUTING: return "Also stops muting single chats. Stops this player from muting notifications.";
            case FRIEND_APPROVAL: return "A parent has to approve every friend request before this player can send or accept it.";
            case NO_HIDING_LAST_ONLINE: return "Friends can always see when this player was last online.";
        }
        throw new IllegalStateException("Unhandled: " + (control));
    }

    private String[] tipFor(Button button) {
        String label = button.getMessage().getString();
        boolean locked = label.endsWith(" (locked)");
        if (locked) {
            label = label.substring(0, label.length() - " (locked)".length());
        }
        int split = label.lastIndexOf(": ");
        String name = split > 0 ? label.substring(0, split) : label;
        if (name.endsWith("...")) {
            name = name.substring(0, name.length() - 3);
        }
        String title = name;
        String text = null;
        if (settingsPage == SettingsPage.NOTIFICATIONS && split > 0) {
            for (UserSettings.NotificationType type : UserSettings.NotificationType.values()) {
                if (type.label().equals(name)) {
                    text = notificationTip(type) + " Click for its options.";
                }
            }
        } else if (settingsPage == SettingsPage.PEOPLE_SOUNDS && split > 0) {
            text = "The sound used for this person's messages. Default uses the normal New message sound.";
        } else if (settingsPage == SettingsPage.PARENTAL_EDIT && split > 0) {
            for (ParentalControls.Control control : ParentalControls.Control.values()) {
                if (control.label().equals(name)) {
                    text = parentalTip(control);
                }
            }
        } else if (settingsPage == SettingsPage.MOD_HIDER && (name.equals("Hidden") || name.equals("Visible"))) {
            for (Object[] row : settingsLabels) {
                if ((Integer) row[1] == button.getY()) {
                    title = (String) row[2];
                }
            }
            text = "Hidden: servers can't see this mod. Visible: servers can see it. Click to switch.";
        } else if (settingsPage == SettingsPage.BLOCKED && name.startsWith("Unblock ")) {
            text = "Lets this player send you messages and requests again.";
        } else if (name.startsWith("Members (")) {
            title = "Members";
            text = "See who is in this group and manage them.";
        } else if (name.startsWith("Invite ") && !TIPS.containsKey(name)) {
            text = "Invite this friend to the group.";
        }
        if (text == null) {
            text = TIPS.get(name);
        }
        if (text == null) {
            return null;
        }
        if (locked) {
            text += " Locked by parental controls.";
        }
        return new String[]{title, text};
    }

    private List<String> wrapTip(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tryLine = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && this.font.width(tryLine) > maxWidth) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(tryLine);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    private void drawSettingTip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        String title = null;
        String text = null;
        if (dropOpen) {
            int[] r = dropRect();
            int index = dropScroll + (mouseY - r[1] - 2) / DROP_ROW;
            if (mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] + 2 && index >= 0 && index < dropChoices.size()
                    && index < dropScroll + DROP_MAX && dropChoices.get(index).desc() != null) {
                title = dropChoices.get(index).text();
                text = dropChoices.get(index).desc();
            }
        } else {
            for (Button button : settingsButtons) {
                if (mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                        && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight()) {
                    String[] tip = tipFor(button);
                    if (tip != null) {
                        title = tip[0];
                        text = tip[1];
                    }
                    break;
                }
            }
        }
        String key = text == null ? null : title + "|" + text;
        long now = System.currentTimeMillis();
        if (key == null || !key.equals(tipKey)) {
            tipKey = key;
            tipSince = now;
        }
        if (key == null || now - tipSince < TIP_DELAY_MS) {
            return;
        }
        HomeStyle.tip(g, this.font, title, text, mouseX, mouseY, this.width, this.height);
    }

    private static int uiHover(int color) {
        return (Math.min(255, (color >>> 24) + 0x1A) << 24) | (color & 0xFFFFFF);
    }

    private enum SettingsLook {PLAIN, PRIMARY, DANGER, BACK}

    private static boolean startsWithAny(String text, String... prefixes) {
        for (String prefix : prefixes) {
            if (text.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOnOffWord(String value) {
        switch (value) {
            case "Yes":
            case "No":
            case "On":
            case "Off":
            case "Enabled":
            case "Disabled":
            case "Allowed":
            case "Blocked":
            case "Show":
            case "Hide": return true;
            default: return false;
        }
    }

    private static boolean isOnWord(String value) {
        switch (value) {
            case "Yes":
            case "On":
            case "Enabled":
            case "Allowed":
            case "Show": return true;
            default: return false;
        }
    }

    private void drawSettingsButtons(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (Button button : settingsButtons) {
            int x = button.getX();
            int y = button.getY();
            int w = button.getWidth();
            int h = button.getHeight();
            boolean enabled = button.active;
            boolean hovered = enabled && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
            String label = button.getMessage().getString();
            boolean locked = label.endsWith(" (locked)");
            if (locked) {
                label = label.substring(0, label.length() - " (locked)".length());
            }
            int textY = y + (h - 8) / 2;
            if (w < 40 && isOnOffWord(label)) {
                boolean on = isOnWord(label);
                HomeStyle.round(g, x + 2, y + 4, 24, 12, 6, !enabled ? UI_DISABLED : on ? HomeStyle.FILL : HomeStyle.TRACK_OFF);
                HomeStyle.round(g, x + (on ? 16 : 4), y + 6, 8, 8, 4, HomeStyle.KNOB);
                continue;
            }
            if (settingsPage == SettingsPage.NOTIFICATIONS && w < 90) {
                HomeStyle.round(g, x, y, w, h, 3, label.endsWith(" ") ? HomeStyle.FILL : hovered ? UI_BUTTON : UI_ROW);
                String tab = label.trim();
                g.text(this.font, tab, x + (w - this.font.width(tab)) / 2, textY, UI_TEXT, false);
                continue;
            }
            int split = label.lastIndexOf(": ");
            if (w >= 90 && split > 0 && split < label.length() - 2) {
                String name = label.substring(0, split);
                String value = locked ? "Locked" : label.substring(split + 2);
                HomeStyle.round(g, x, y, w, h, 3, hovered ? UI_BUTTON : UI_ROW);
                int right = x + w - 8;
                if (!locked && isOnOffWord(value)) {
                    boolean on = isOnWord(value);
                    int sw = 22;
                    int sh = 12;
                    int sx = right - sw;
                    int sy = y + (h - sh) / 2;
                    HomeStyle.round(g, sx, sy, sw, sh, sh / 2, !enabled ? UI_DISABLED : on ? HomeStyle.FILL : HomeStyle.TRACK_OFF);
                    int knob = sh - 4;
                    int kx = on ? sx + sw - knob - 2 : sx + 2;
                    HomeStyle.round(g, kx, sy + 2, knob, knob, knob / 2, HomeStyle.KNOB);
                    right = sx - 6;
                } else {
                    boolean dropdown = dropdownButtons.contains(button) && !locked;
                    if (dropdown) {
                        int ty = y + h / 2 - 1;
                        int tc = enabled ? UI_MUTED : UI_DISABLED;
                        g.fill(right - 5, ty, right, ty + 1, tc);
                        g.fill(right - 4, ty + 1, right - 1, ty + 2, tc);
                        g.fill(right - 3, ty + 2, right - 2, ty + 3, tc);
                        right -= 10;
                    }
                    int valueMax = Math.max(w / 3, w - this.font.width(name) - 30);
                    String shown = this.font.plainSubstrByWidth(value, valueMax);
                    int vw = this.font.width(shown);
                    g.text(this.font, shown, right - vw, textY, !enabled || locked ? UI_DISABLED : hovered ? UI_TEXT : UI_ACCENT, false);
                    right -= vw + 6;
                }
                String shownName = this.font.plainSubstrByWidth(name, Math.max(10, right - (x + 8)));
                g.text(this.font, shownName, x + 8, textY, enabled ? UI_TEXT : UI_DISABLED, false);
                continue;
            }
            if (w >= 90 && label.endsWith("...")) {
                String name = this.font.plainSubstrByWidth(label.substring(0, label.length() - 3), Math.max(10, w - 28));
                HomeStyle.round(g, x, y, w, h, 3, hovered ? UI_BUTTON : UI_ROW);
                g.text(this.font, name, x + 8, textY, enabled ? UI_TEXT : UI_DISABLED, false);
                g.text(this.font, ">", x + w - 12, textY, enabled ? UI_MUTED : UI_DISABLED, false);
                continue;
            }
            SettingsLook look = SettingsLook.PLAIN;
            if (startsWithAny(label, "Done", "Save", "Create", "Send", "Apply", "Confirm", "Add ", "Invite")) {
                look = SettingsLook.PRIMARY;
            } else if (startsWithAny(label, "Purge", "Delete", "Leave", "Remove", "Kick", "Disband", "Reset")) {
                look = SettingsLook.DANGER;
            } else if (startsWithAny(label, "Back", "Cancel", "Close")) {
                look = SettingsLook.BACK;
            }
            int base;
            switch (look) {
                case PRIMARY: base = HomeStyle.ACCENT_SOFT; break;
                case DANGER: base = UI_DANGER; break;
                default: base = label.equals("Hidden") ? HomeStyle.ACCENT_SOFT : UI_ROW; break;
            }
            if (!enabled) {
                base = 0x0CFFFFFF;
            }
            HomeStyle.round(g, x, y, w, h, 3, hovered ? uiHover(base) : base);
            String text = this.font.plainSubstrByWidth(locked ? label + " (locked)" : label, w - 8);
            int color = !enabled ? UI_DISABLED : look == SettingsLook.BACK ? HomeStyle.SOFT_TEXT : 0xFFFFFFFF;
            g.text(this.font, text, x + (w - this.font.width(text)) / 2, textY, color, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (dropOpen && confirm == null && settingsPage != SettingsPage.NONE) {
            int[] r = dropRect();
            if (event.button() == 0 && event.x() >= r[0] && event.x() < r[0] + r[2]
                    && event.y() >= r[1] + 2 && event.y() < r[1] + r[3] - 2) {
                int index = dropScroll + (int) ((event.y() - r[1] - 2) / DROP_ROW);
                if (index >= 0 && index < dropChoices.size() && index < dropScroll + DROP_MAX) {
                    Runnable pick = dropChoices.get(index).pick();
                    closeDropdown();
                    pick.run();
                    return true;
                }
            }
            closeDropdown();
            return true;
        }
        if (confirm != null) {
            for (Button button : confirmButtons) {
                if (button.mouseClicked(event, doubleClick)) {
                    return true;
                }
            }
            return true;
        }
        if (settingsPage == SettingsPage.NONE && handleZoneClick(event.x(), event.y(), event.button())) {
            return true;
        }
        if (event.button() == 0 && settingsPage != SettingsPage.NONE && settingsBarTotal > settingsBarVisible
                && event.x() >= settingsBarX - 4 && event.x() < settingsBarX + 10
                && event.y() >= settingsBarTop && event.y() < settingsBarBottom) {
            draggingSettingsBar = true;
            scrollSettingsToMouse(event.y());
            return true;
        }
        if (event.button() == 0 && chatPanel != null && chatTarget != ChatTarget.NONE && settingsPage == SettingsPage.NONE) {
            if (chatPanel.mouseClicked(event.x(), event.y(), 0)) {
                this.setFocused(null);
                return true;
            }
            chatPanel.setFocused(false);
        }
        if (event.button() == 1) {
            for (RightClick target : rightClicks) {
                if (event.x() >= target.x() && event.x() < target.x() + target.w()
                        && event.y() >= target.y() && event.y() < target.y() + target.h()) {
                    target.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (chatPanel != null && chatTarget != ChatTarget.NONE && settingsPage == SettingsPage.NONE && confirm == null
                && chatPanel.mouseDragged(event.x(), event.y())) {
            return true;
        }
        if (draggingSettingsBar) {
            scrollSettingsToMouse(event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (chatPanel != null && chatTarget != ChatTarget.NONE && settingsPage == SettingsPage.NONE && confirm == null
                && chatPanel.mouseReleased(event.x(), event.y())) {
            return true;
        }
        if (draggingSettingsBar) {
            draggingSettingsBar = false;
            return true;
        }
        if (draggingBarId >= 0) {
            draggingBarId = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (confirm != null) {
            return true;
        }
        if (dropOpen) {
            if (dropChoices.size() > DROP_MAX) {
                dropScroll = clampScroll(dropScroll + (verticalAmount > 0 ? -1 : 1), dropChoices.size(), DROP_MAX);
            }
            return true;
        }
        if (settingsPage == SettingsPage.NONE && chatPanel != null && chatTarget != ChatTarget.NONE
                && chatPanel.mouseScrolled(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (settingsPage != SettingsPage.NONE && settingsBarTotal > settingsBarVisible) {
            int wanted = clampScroll(settingsScroll + (verticalAmount > 0 ? -1 : 1), settingsBarTotal, settingsBarVisible);
            if (wanted != settingsScroll) {
                settingsScroll = wanted;
                rebuildAll();
            }
            return true;
        }
        if (settingsPage == SettingsPage.NONE && handleSidebarScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private static UUID myUuid() {
        return PlayerIdentity.localUuid();
    }

    private String blockLabel(UUID uuid) {
        return SocialService.get().isBlocked(uuid) ? "Unblock" : "Block";
    }

    private void askBlock(UUID uuid, String name, Runnable afterwards) {
        if (SocialService.get().isBlocked(uuid)) {
            SocialService.get().unblockPlayer(uuid, () -> {
                rebuildAll();
            });
            return;
        }
        openConfirm("Block " + name + "?", Compat.listOf("They won't be able to send you friend requests,",
                        "messages or invites, and you stop being friends.", "You can unblock them in Settings."),
                () -> SocialService.get().blockPlayer(uuid, name, () -> {
                    afterwards.run();
                    rebuildAll();
                }));
    }

    private void openReport(UUID uuid, String name) {
        reportUuid = uuid;
        reportName = name;
        reportReasonText = "";
        reportIncludeChat = true;
        reportNote = "";
        goToSettingsPage(SettingsPage.REPORT);
    }

    private boolean amIJoinable() {
        return SocialService.get().amIJoinable();
    }

    private void openDirectChat(UUID uuid, String username) {
        SocialService.get().reopenChat(uuid);
        friendsOpen = false;
        chatTarget = ChatTarget.DIRECT;
        chatFriendUuid = uuid;
        chatFriendName = username;
        chatScroll = 0;
        lastKnownTranscriptSize = -1;
    }

    private List<TranscriptLine> currentTranscript() {
        switch (chatTarget) {
            case DIRECT: return chatFriendUuid == null ? Compat.listOf() : SocialService.get().directTranscript(chatFriendUuid);
            case PARTY: return SocialService.get().partyTranscript();
            case GROUP: return chatGroupId == null ? Compat.listOf() : SocialService.get().groups().transcript(chatGroupId);
            case NONE: return Compat.listOf();
        }
        throw new IllegalStateException("Unhandled: " + (chatTarget));
    }

    private void addFrozenChat() {
        if (friendsOpen || chatTarget == ChatTarget.NONE || chatPanel == null) {
            return;
        }
        int x = midX0();
        int w = midWidth();
        int buttonY = this.height - 8 - ROW_HEIGHT;
        String send = chatPanel.isEditing() ? "Save" : "Send";
        staticPainters.add((g, mx, my) -> {
            chatPanel.extractRenderState(g, -1000, -1000, 0.0F);
            frozenButton(g, x + chatPanel.inputWidth() + 4, buttonY, ChatPanel.PLUS_WIDTH, "+");
            frozenButton(g, x + w - ChatPanel.SEND_WIDTH, buttonY, ChatPanel.SEND_WIDTH, send);
        });
    }

    private void frozenButton(GuiGraphicsExtractor g, int x, int y, int w, String label) {
        HomeStyle.round(g, x, y, w, ROW_HEIGHT, 3, HomeStyle.ROW);
        g.text(this.font, label, x + (w - this.font.width(label)) / 2, y + (ROW_HEIGHT - 8) / 2, HomeStyle.TEXT, false);
    }

    private void buildChatRegion() {
        if (friendsOpen) {
            return;
        }
        if (chatTarget == ChatTarget.NONE) {
            return;
        }
        int x = midX0();
        int w = midWidth();
        SocialService service = SocialService.get();

        List<TranscriptLine> transcript = currentTranscript();
        lastKnownTranscriptSize = transcript.size();

        if (chatPanel == null) {
            chatPanel = new ChatPanel(this.font, chatActions);
        }
        boolean party = chatTarget == ChatTarget.PARTY || chatTarget == ChatTarget.GROUP;
        boolean group = chatTarget == ChatTarget.GROUP;
                if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null && !staticSidebar) {
            PartyInfo mine = service.currentParty();
            int shown = 0;
            for (PartyInvite invite : service.incomingPartyInvitesSnapshot()) {
                if (invite.fromUuid().equals(chatFriendUuid) && (mine == null || invite.isGroup() || !invite.partyId().equals(mine.partyId()))) {
                    final int by = 8 + shown * 30;
                    shown++;
                    String what = invite.isGroup() ? "the group chat " + invite.partyName() : "their guild";
                    String text = chatFriendName + " invited you to " + what;
                    int bannerW = w;
                    frontPainters.add((g, mx, my) -> {
                        fillRounded(g, x, by, bannerW, 26, 0x55000000);
                        g.fill(x + 1, by + 3, x + 3, by + 23, 0x99FFFFFF);
                        g.text(this.font, fit(text, bannerW - 170), x + 10, by + 9, 0xFFFFFFFF, true);
                    });
                    textButton(x + bannerW - 150, by + 4, 70, 18, "Join", () -> service.acceptPartyInvite(invite, () -> {
                        if (invite.isGroup() && service.groups().info(invite.partyId()) != null) {
                            openGroupSidebar(invite.partyId());
                        } else if (!invite.isGroup()) {
                            openPartySidebar();
                        } else {
                            rebuildAll();
                        }
                    }));
                    textButton(x + bannerW - 76, by + 4, 70, 18, "Decline", () -> service.declinePartyInvite(invite, this::rebuildAll));
                }
            }
        }
        chatPanel.setBounds(x, 8, w, this.height - 8);
        chatPanel.setData(transcript, party, party ? null : chatFriendUuid, party ? "" : chatFriendName,
                party ? null : service.seenUpToId(chatFriendUuid),
                group ? 0L : party ? service.partyUnreadDividerMillis() : service.unreadDividerMillis(chatFriendUuid),
                group ? "group-" + chatGroupId : party ? "party" : "dm-" + chatFriendUuid);
        addRenderableOnly(chatPanel);

        int buttonY = this.height - 8 - ROW_HEIGHT;
        addRow(x + chatPanel.inputWidth() + 4, buttonY, ChatPanel.PLUS_WIDTH, "+", button ->
        {
                    Minecraft.getInstance().setScreenAndShow(new ScreenshotsScreen(this, picture -> chatPanel.attachImage(picture)));
                });
        addRow(x + w - ChatPanel.SEND_WIDTH, buttonY, ChatPanel.SEND_WIDTH, chatPanel.isEditing() ? "Save" : "Send", button -> {
            chatPanel.submit();
            chatPanel.setFocused(true);
        });
        addRenderableOnly((Renderable) (graphics, mouseX, mouseY, partialTick) ->
                chatPanel.drawPinsOverlay(graphics, mouseX, mouseY, this.width, this.height));
    }

    private final ChatPanel.Actions chatActions = new ChatPanel.Actions() {
        @Override
        public void send(String text, ChatPayload.Reply reply, Path image) {
            if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null) {
                SocialService.get().sendDirect(chatFriendUuid, chatFriendName, text, reply, image);
            } else if (chatTarget == ChatTarget.PARTY) {
                SocialService.get().sendPartyMessage(text, reply, image);
            } else if (chatTarget == ChatTarget.GROUP && chatGroupId != null) {
                SocialService.get().sendGroupMessage(chatGroupId, text, reply, image);
            }
            rebuildAll();
        }

        @Override
        public void edit(String id, String newText) {
            if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null) {
                SocialService.get().editDirectMessage(chatFriendUuid, id, newText);
            } else if (chatTarget == ChatTarget.PARTY) {
                SocialService.get().editPartyMessage(id, newText);
            } else if (chatTarget == ChatTarget.GROUP && chatGroupId != null) {
                SocialService.get().editGroupMessage(chatGroupId, id, newText);
            }
            rebuildAll();
        }

        @Override
        public void delete(String id) {
            if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null) {
                SocialService.get().deleteDirectMessage(chatFriendUuid, id);
            } else if (chatTarget == ChatTarget.PARTY) {
                SocialService.get().deletePartyMessage(id);
            } else if (chatTarget == ChatTarget.GROUP && chatGroupId != null) {
                SocialService.get().deleteGroupMessage(chatGroupId, id);
            }
            rebuildAll();
        }

        @Override
        public void pin(String id, boolean on) {
            if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null) {
                SocialService.get().setDirectPinned(chatFriendUuid, id, on);
            } else if (chatTarget == ChatTarget.PARTY) {
                SocialService.get().setPartyPinned(id, on);
            } else if (chatTarget == ChatTarget.GROUP && chatGroupId != null) {
                SocialService.get().setGroupPinned(chatGroupId, id, on);
            }
            rebuildAll();
        }

        @Override
        public void openImage(String imageId) {
            Minecraft.getInstance().setScreenAndShow(new ScreenshotEditorScreen(SocialScreen.this, imageId));
        }

        @Override
        public void openLink(String url) {
            try {
                ConfirmLinkScreen.confirmLinkNow(SocialScreen.this, URI.create(url));
            } catch (IllegalArgumentException e) {
            }
        }
    };

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (settingsPage == SettingsPage.NONE && confirm == null && (event.key() == 257 || event.key() == 335) && handleSidebarEnter()) {
            return true;
        }
        if (chatPanelHasKeyboard() && chatPanel.keyPressed(event.key(), event.modifiers())) {
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (chatPanelHasKeyboard() && chatPanel.charTyped(event.codepoint())) {
            return true;
        }
        return super.charTyped(event);
    }

    private boolean chatPanelHasKeyboard() {
        return chatPanel != null && chatTarget != ChatTarget.NONE && settingsPage == SettingsPage.NONE && confirm == null
                && chatPanel.wantsKeys() && !(this.getFocused() instanceof EditBox);
    }

    private static String badge(int count) {
        if (count <= 0) {
            return "";
        }
        return count > 99 ? " (99+)" : " (" + count + ")";
    }

    private int chatSeenAndDividerHash() {
        SocialService service = SocialService.get();
        if (chatTarget == ChatTarget.DIRECT && chatFriendUuid != null) {
            return Objects.hash(service.seenUpToId(chatFriendUuid), service.unreadDividerMillis(chatFriendUuid));
        }
        return chatTarget == ChatTarget.PARTY ? Long.hashCode(service.partyUnreadDividerMillis()) : 0;
    }

    private int clampScroll(int requested, int totalItems, int visibleCount) {
        int maxScroll = Math.max(0, totalItems - visibleCount);
        return Math.max(0, Math.min(requested, maxScroll));
    }

    private Button addRow(int x, int y, int w, String label, Button.OnPress onPress) {
        Button button = Button.builder(Component.literal(label), onPress).bounds(x, y, w, ROW_HEIGHT).build();
        return addOurWidget(button);
    }

    private <T extends GuiEventListener & Renderable> T addOurWidget(T widget) {
        AbstractWidget abstractWidget;
        if ((widget instanceof AbstractWidget && (abstractWidget = (AbstractWidget) widget) != null)) {
            if (sectionWidgets != null) {
                sectionWidgets.add(abstractWidget);
            }
        }
        return addRenderableWidget(widget);
    }

    private boolean isMe(UUID uuid) {
        return uuid != null && uuid.equals(PlayerIdentity.localUuid());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (chatPanelHasKeyboard()) {
            caldoris.hearth.client.TextInput.keepOn();
        }
        drawScreen(graphics, mouseX, mouseY, partialTick);
        updateCursor(mouseX, mouseY);
    }

    private void updateCursor(int mouseX, int mouseY) {
        boolean typing = chatPanel != null && chatPanel.wantsTypingCursor();
        boolean hand = false;
        if (dropOpen) {
            int[] r = dropRect();
            hand = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] + 2 && mouseY < r[1] + r[3] - 2;
            typing = false;
        } else if (confirm != null) {
            for (Button button : confirmButtons) {
                hand |= button.active && button.isMouseOver(mouseX, mouseY);
            }
            typing = false;
        } else {
            hand = overClickableZone(mouseX, mouseY) || (chatPanel != null && chatPanel.wantsHand(mouseX, mouseY));
            CursorHover.update(this, mouseX, mouseY, hand, typing);
            return;
        }
        CursorHover.apply(hand, typing);
    }

    private boolean overClickableZone(double mouseX, double mouseY) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone zone = zones.get(i);
            if (zone.action() != null && zone.rect().has(mouseX, mouseY) && (zone.gate() == null || zone.gate().has(mouseX, mouseY))) {
                return true;
            }
        }
        return false;
    }

    private void drawScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (settingsPage != SettingsPage.NONE && confirm == null) {
            for (Painter painter : staticPainters) {
                painter.paint(graphics, -1000, -1000);
            }
            graphics.fill(0, 0, this.width, this.height, 0x22000000);
        }
        if (confirm != null) {
            if (settingsPage == SettingsPage.NONE) {
                drawSidebarBack(graphics, -1000, -1000);
                drawSidebarFront(graphics, -1000, -1000);
            } else {
                for (Painter painter : staticPainters) {
                    painter.paint(graphics, -1000, -1000);
                }
                drawSettingsPanel(graphics);
                drawSettingsText(graphics, -1000, -1000);
            }
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
            return;
        }
        if (settingsPage == SettingsPage.NONE) {
            drawSidebarBack(graphics, mouseX, mouseY);
        }
        if (settingsPage != SettingsPage.NONE) {
            drawSettingsPanel(graphics);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (settingsPage == SettingsPage.NONE) {
            drawSidebarFront(graphics, mouseX, mouseY);
        }
        if (settingsPage != SettingsPage.NONE && confirm == null) {
            drawSettingsText(graphics, mouseX, mouseY);
            for (Painter painter : frontPainters) {
                painter.paint(graphics, mouseX, mouseY);
            }
        }
    }

    @Override
    public void onClose() {
        GuiCursor.setHand(false);
        GuiCursor.setIBeam(false);
        if (dropOpen) {
            closeDropdown();
            return;
        }
        if (confirm != null) {
            closeConfirm();
            return;
        }
        if (settingsPage != SettingsPage.NONE) {
            settingsBack();
            return;
        }
        Minecraft.getInstance().setScreenAndShow(this.parent);
    }
}
