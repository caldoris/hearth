package caldoris.hearth.client;


import caldoris.hearth.util.Compat;
import caldoris.hearth.backend.SocialModels.Presence;
import caldoris.hearth.identity.PlayerIdentity;
import caldoris.hearth.social.ChatPayload;
import caldoris.hearth.social.SocialService;
import caldoris.hearth.social.SocialService.TranscriptLine;
import caldoris.hearth.compat.Minecraft;
import caldoris.hearth.compat.Font;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.Renderable;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatPanel implements Renderable {
    public interface Actions {
        void send(String text, ChatPayload.Reply reply, Path image);

        void edit(String id, String newText);

        void delete(String id);

        void pin(String id, boolean on);

        void openLink(String url);

        void openImage(String imageId);
    }

    public static final int MAX_LENGTH = 4000;
    public static final int PLUS_WIDTH = 18;
    public static final int SEND_WIDTH = 66;

    private static final int LINE_H = 10;
    private static final int HEAD = 16;
    private static final int SIDE = HEAD + 4;
    private static final int TOOLBAR_ROOM = 80;
    private static final int PAD_X = 4;
    private static final int TOP_BAR = 12;
    private static final int MAX_INPUT_LINES = 5;
    private static final int MAX_RUN_LINES = 12;
    private static final long GROUP_MILLIS = 5 * 60 * 1000L;

    public static final int MODAL_DIM = 0xA0000000;

    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFF9A9A9A;
    private static final int LIGHT_GRAY = 0xFFC0C0C0;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int GOLD = 0xFF3F9595;
    private static final int RED = 0xFFFF5555;
    private static final int LINK_COLOR = 0xFF6CB4FF;
    private static final int MINE_BUBBLE = 0xFF2F6EB5;
    private static final int THEIRS_BUBBLE = 0xFF454545;
    private static final int SELECTION = 0xAA3E7BFF;

    private static final int KEY_SPACE = 32, KEY_A = 65, KEY_C = 67, KEY_V = 86, KEY_X = 88,
            KEY_ESCAPE = 256, KEY_ENTER = 257, KEY_BACKSPACE = 259, KEY_DELETE = 261,
            KEY_RIGHT = 262, KEY_LEFT = 263, KEY_DOWN = 264, KEY_UP = 265, KEY_HOME = 268, KEY_END = 269,
            KEY_KP_ENTER = 335;
    private static final int MOD_SHIFT = 1, MOD_CONTROL = 2, MOD_SUPER = 8;

    private static final Pattern LINK = Pattern.compile("(https?://|www\\.)[^\\s]+", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault());
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault());
    private static final DateTimeFormatter DAY_YEAR_FORMAT = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.getDefault());
    private static final DateTimeFormatter STAMP_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.getDefault());

    private static final String[] ICON_PENCIL = {
            ".......##", "......###", ".....###.", "....###..", "...###...", "..###....", ".###.....", ".##......", "#........"};
    private static final String[] ICON_TRASH = {
            "...###...", "#########", ".#######.", ".#.#.#.#.", ".#.#.#.#.", ".#.#.#.#.", ".#.#.#.#.", ".#######.", "........."};
    private static final String[] ICON_PIN = {
            "..#####..", "..#####..", "...###...", "...###...", ".#######.", "....#....", "....#....", "....#....", "....#...."};
    private static final String[] ICON_REPLY = {
            "...#.....", "..##.....", ".#######.", "..##...#.", "...#...#.", ".......#.", ".......#.", ".......#.", "........."};
    private static final int ICON = 9;

    private enum Kind {DAY, UNREAD, NAME, PAD_TOP, QUOTE, IMAGE, TEXT, PAD_BOTTOM, SEEN, GAP}

    private static final class LinkSpan {
        private final int start;
        private final int end;
        private final String url;

        public LinkSpan(int start, int end, String url) {
            this.start = start;
            this.end = end;
            this.url = url;
        }

        public int start() { return start; }

        public int end() { return end; }

        public String url() { return url; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof LinkSpan)) return false;
            LinkSpan that = (LinkSpan) o;
            return start == that.start && end == that.end && java.util.Objects.equals(url, that.url);
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { start, end, url });
        }

        @Override
        public String toString() {
            return "LinkSpan[" + "start=" + start + ", " + "end=" + end + ", " + "url=" + url + "]";
        }
    }

    private boolean missingHovered;

    private static final class Msg {
        TranscriptLine line;
        boolean mine;
        boolean showHeader;
        String shown;
        List<int[]> ranges;
        List<LinkSpan> links;
        int bx0;
        int bx1;
        String name;
        String time;
        boolean pending;
        UUID head;
        String quote;
        int imageW;
        int imageH;
        String missingName;
        int firstRow;
        int height;
        boolean hasId;
        boolean right;
    }

    private static final class Row {
        Kind kind;
        int height;
        int top;
        Msg msg;
        int textIndex;
        String label;
    }

    private static final int A_LINK = 0, A_EDIT = 1, A_DELETE = 2, A_REPLY = 3, A_PIN = 4, A_QUOTE = 5,
            A_ZOOM = 6, A_CANCEL_REPLY = 7, A_REMOVE_PICTURE = 8, A_UNPIN = 9, A_OPEN_PIN = 10, A_CLOSE_MODAL = 11,
            A_JUMP = 12, A_SEARCH = 13, A_MUTE = 14;

    private static final class Hit {
        private final int x;
        private final int y;
        private final int w;
        private final int h;
        private final int action;
        private final Msg msg;
        private final String data;
        private final int span;

        public Hit(int x, int y, int w, int h, int action, Msg msg, String data, int span) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
            this.msg = msg;
            this.data = data;
            this.span = span;
        }

        public int x() { return x; }

        public int y() { return y; }

        public int w() { return w; }

        public int h() { return h; }

        public int action() { return action; }

        public Msg msg() { return msg; }

        public String data() { return data; }

        public int span() { return span; }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Hit)) return false;
            Hit that = (Hit) o;
            return x == that.x && y == that.y && w == that.w && h == that.h && action == that.action && java.util.Objects.equals(msg, that.msg) && java.util.Objects.equals(data, that.data) && span == that.span;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { x, y, w, h, action, msg, data, span });
        }

        @Override
        public String toString() {
            return "Hit[" + "x=" + x + ", " + "y=" + y + ", " + "w=" + w + ", " + "h=" + h + ", " + "action=" + action + ", " + "msg=" + msg + ", " + "data=" + data + ", " + "span=" + span + "]";
        }
    }

    private static final class MsgPos {
        private final int msg;
        private final int ch;

        public MsgPos(int msg, int ch) {
            this.msg = msg;
            this.ch = ch;
        }

        public int msg() { return msg; }

        public int ch() { return ch; }


        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MsgPos)) return false;
            MsgPos that = (MsgPos) o;
            return msg == that.msg && ch == that.ch;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.deepHashCode(new Object[] { msg, ch });
        }

        @Override
        public String toString() {
            return "MsgPos[" + "msg=" + msg + ", " + "ch=" + ch + "]";
        }
    }

    private final Font font;
    private final Actions actions;

    private int x;
    private int top;
    private int w;
    private int bottom;
    private int viewTop;
    private int viewBottom;
    private int inputTop;

    private List<TranscriptLine> lines = Compat.listOf();
    private boolean party;
    private UUID otherUuid;
    private String otherName = "";
    private String seenId;
    private long unreadMillis;
    private String conversationKey = "";
    private int layoutKey = Integer.MIN_VALUE;

    private final List<Row> rows = new ArrayList<>();
    private final List<Msg> msgs = new ArrayList<>();
    private int contentHeight;
    private int scrollPx;
    private int thumbTopY;
    private int thumbHeight;
    private boolean draggingScrollbar;
    private int scrollGrab;
    private int lastViewHeight;

    private boolean typingWish;

    public boolean wantsTypingCursor() {
        boolean wish = typingWish;
        typingWish = false;
        return wish;
    }

    public boolean wantsHand(double mouseX, double mouseY) {
        for (Hit hit : pinsOpen ? modalHits : hits) {
            if (hit.contains(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    private List<Hit> hits = new ArrayList<>();
    private List<Hit> previousHits = new ArrayList<>();
    private List<Hit> modalHits = new ArrayList<>();
    private String confirmDeleteId;
    private Msg hoverLinkMsg;
    private int hoverLinkSpan = -1;
    private final Map<UUID, PlayerHeadIcon> heads = new HashMap<>();
    private boolean pinsOpen;
    private String search;
    private int pinScroll;
    private int pinThumbTop;
    private int pinThumbHeight;
    private int pinTrackTop;
    private int pinTrackBottom;
    private int pinTrackX;
    private boolean draggingPinScrollbar;
    private int pinGrab;
    private ChatPayload.Reply replyTo;
    private Path attachment;
    private String flashId;
    private long flashStart;

    private MsgPos msgAnchor;
    private MsgPos msgEnd;
    private boolean draggingMessages;
    private boolean draggingInput;
    private boolean dragged;
    private double pressX;
    private double pressY;
    private String pressedLink;

    private final StringBuilder text = new StringBuilder();
    private int caret;
    private int selAnchor = -1;
    private int inputScrollLine;
    private boolean focused;
    private String editingId;
    private String stashedDraft = "";

    public ChatPanel(Font font, Actions actions) {
        this.font = font;
        this.actions = actions;
    }

    public void setBounds(int x, int top, int w, int bottom) {
        this.x = x;
        this.top = top;
        this.w = w;
        this.bottom = bottom;
    }

    public void setData(List<TranscriptLine> lines, boolean party, UUID otherUuid, String otherName,
                        String seenId, long unreadMillis, String conversationKey) {
        if (!Objects.equals(this.conversationKey, conversationKey)) {
            this.conversationKey = conversationKey;
            scrollPx = 0;
            layoutKey = Integer.MIN_VALUE;
            contentHeight = 0;
            confirmDeleteId = null;
            text.setLength(0);
            caret = 0;
            selAnchor = -1;
            inputScrollLine = 0;
            editingId = null;
            stashedDraft = "";
            replyTo = null;
            attachment = null;
            pinsOpen = false;
            search = null;
            pinScroll = 0;
            flashId = null;
            msgAnchor = null;
            msgEnd = null;
            focused = true;
        }
        this.lines = lines;
        this.party = party;
        this.otherUuid = otherUuid;
        this.otherName = otherName == null ? "" : otherName;
        this.seenId = seenId;
        this.unreadMillis = unreadMillis;
        int key = Objects.hash(lines.hashCode(), w, party, seenId, unreadMillis, SocialService.get().pendingSendHash(), discord());
        if (key != layoutKey) {
            layoutKey = key;
            relayout();
        }
    }

    public boolean isFocused() {
        return focused;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    public boolean isEditing() {
        return editingId != null;
    }

    public boolean wantsKeys() {
        return focused || pinsOpen || msgAnchor != null;
    }

    public void attachImage(Path file) {
        this.attachment = file;
        this.focused = true;
    }

    public int inputWidth() {
        return Math.max(40, w - SEND_WIDTH - PLUS_WIDTH - 8);
    }

    public int inputHeight() {
        int count = Math.min(MAX_INPUT_LINES, wrap(text.toString(), inputTextWidth()).size());
        return count <= 1 ? 18 : count * LINE_H + 10;
    }

    private int inputPad() {
        return 5;
    }

    private int inputTextWidth() {
        return Math.max(20, inputWidth() - 2 * PAD_X);
    }

    private int bannersHeight() {
        return ((editingId != null ? 1 : 0) + (replyTo != null ? 1 : 0)) * 12 + (attachment != null ? 52 : 0);
    }

    private void addRow(Kind kind, int height, Msg msg, int textIndex, String label) {
        Row row = new Row();
        row.kind = kind;
        row.height = height;
        row.top = contentHeight;
        row.msg = msg;
        row.textIndex = textIndex;
        row.label = label;
        rows.add(row);
        contentHeight += height;
    }

    private String fit(String s, int maxWidth) {
        if (font.width(s) <= maxWidth) {
            return s;
        }
        String dots = "...";
        int end = s.length();
        while (end > 0 && font.width(s.substring(0, end)) + font.width(dots) > maxWidth) {
            end--;
        }
        return s.substring(0, end) + dots;
    }

    private boolean discord() {
        return SocialService.get().settings().discordChatStyle;
    }

    private void relayout() {
        int previousHeight = contentHeight;
        rows.clear();
        msgs.clear();
        contentHeight = 0;

        int maxBubble = Math.max(60, w - SIDE - 8 - TOOLBAR_ROOM);
        int maxText = maxBubble - 2 * PAD_X;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        LocalDate lastDay = null;
        boolean dividerPlaced = false;
        UUID me = PlayerIdentity.localUuid();

        Msg previous = null;
        int runLines = 0;
        for (int index = 0; index < lines.size(); index++) {
            TranscriptLine line = lines.get(index);
            ZonedDateTime when = Instant.ofEpochMilli(line.atMillis()).atZone(zone);
            LocalDate day = when.toLocalDate();
            boolean newDay = !day.equals(lastDay);
            if (newDay) {
                lastDay = day;
                String label;
                if (day.equals(today)) {
                    label = "Today";
                } else if (day.equals(today.minusDays(1))) {
                    label = "Yesterday";
                } else {
                    label = (day.getYear() == today.getYear() ? DAY_FORMAT : DAY_YEAR_FORMAT).format(day);
                }
                addRow(Kind.DAY, 14, null, 0, label);
            }
            boolean unreadHere = false;
            if (!dividerPlaced && unreadMillis > 0 && !line.outgoing() && line.atMillis() >= unreadMillis) {
                dividerPlaced = true;
                unreadHere = true;
                addRow(Kind.UNREAD, 14, null, 0, "New messages");
            }

            Msg m = new Msg();
            m.line = line;
            m.mine = line.outgoing();
            m.right = m.mine && !discord();
            m.shown = SocialService.get().filtered(line.text()).replace('\u00a7', '\u00b7');
            m.ranges = wrap(m.shown, maxText);
            m.links = findLinks(m.shown);
            m.pending = SocialService.get().isPendingSend(line.id());
            m.hasId = line.id() != null && !m.pending;
            m.name = m.mine ? PlayerIdentity.localUsername()
                    : (line.authorName() != null && !line.authorName().isEmpty() ? line.authorName() : otherName);
            m.head = m.mine ? me : parseUuid(line.authorUuid(), otherUuid);
            m.time = TIME_FORMAT.format(when) + (line.edited() ? " (edited)" : "");

            boolean continuation = previous != null && !newDay && !unreadHere
                    && previous.mine == m.mine
                    && (m.mine || Objects.equals(previous.head, m.head))
                    && line.atMillis() - previous.line.atMillis() <= GROUP_MILLIS
                    && line.atMillis() >= previous.line.atMillis()
                    && (!discord() || runLines < MAX_RUN_LINES);
            runLines = continuation ? runLines + m.ranges.size() : m.ranges.size();
            m.showHeader = !continuation;
            if (previous != null && continuation) {
                Row gap = rows.get(rows.size() - 1);
                if (gap.kind == Kind.GAP) {
                    int target = discord() ? 0 : 2;
                    int diff = gap.height - target;
                    contentHeight -= diff;
                    gap.height = target;
                    previous.height -= diff;
                }
            }

            if (line.replyId() != null) {
                String who = line.replyAuthor() == null ? "" : line.replyAuthor();
                String quoted = line.replyText() == null ? "" : line.replyText().replace('\n', ' ');
                m.quote = fit(who + ": " + quoted, maxText);
            }
            if (line.imageId() != null) {
                int iw = line.imageW() > 0 ? line.imageW() : 160;
                int ih = line.imageH() > 0 ? line.imageH() : 90;
                double scale = Math.min(1.0, Math.min(Math.min(240.0, maxText) / iw, 150.0 / ih));
                m.imageW = Math.max(16, (int) Math.round(iw * scale));
                m.imageH = Math.max(9, (int) Math.round(ih * scale));
                if (!ChatImages.exists(line.imageId()) && System.currentTimeMillis() - line.atMillis() >= 30_000L) {
                    m.missingName = fit(caldoris.hearth.social.ImageService.nameOf(line.imageId()), maxText);
                    m.imageW = Math.max(16, font.width("\u00a7n" + m.missingName));
                    m.imageH = LINE_H - 2;
                }
            }
            boolean hasText = !m.shown.isEmpty() || (m.imageW == 0 && m.quote == null);
            int widest = 0;
            if (hasText) {
                for (int[] range : m.ranges) {
                    widest = Math.max(widest, font.width(m.shown.substring(range[0], range[1])));
                }
            }
            if (m.quote != null) {
                widest = Math.max(widest, font.width(m.quote) + 6);
            }
            widest = Math.max(widest, m.imageW);
            int bubbleWidth = Math.max(24, widest + 2 * PAD_X);
            if (m.right) {
                m.bx1 = w - SIDE - 2;
                m.bx0 = m.bx1 - bubbleWidth;
            } else {
                m.bx0 = SIDE + 2;
                m.bx1 = m.bx0 + bubbleWidth;
            }

            m.firstRow = rows.size();
            int blockStart = contentHeight;
            if (m.showHeader) {
                addRow(Kind.NAME, LINE_H, m, 0, null);
            }
            addRow(Kind.PAD_TOP, discord() ? 1 : 2, m, 0, null);
            if (m.quote != null) {
                addRow(Kind.QUOTE, LINE_H, m, 0, null);
            }
            if (m.imageW > 0) {
                addRow(Kind.IMAGE, m.imageH + 2, m, 0, null);
            }
            if (hasText) {
                for (int i = 0; i < m.ranges.size(); i++) {
                    addRow(Kind.TEXT, LINE_H, m, i, null);
                }
            }
            addRow(Kind.PAD_BOTTOM, discord() ? 0 : 2, m, 0, null);
            if (!party && m.mine && line.id() != null && line.id().equals(seenId)) {
                addRow(Kind.SEEN, 10, m, 0, null);
            }
            addRow(Kind.GAP, 4, m, 0, null);
            m.height = contentHeight - blockStart;
            msgs.add(m);
            previous = m;
        }

        if (scrollPx > 0 && previousHeight > 0) {
            scrollPx += Math.max(0, contentHeight - previousHeight);
        }
    }

    private static UUID parseUuid(String value, UUID fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static List<LinkSpan> findLinks(String text) {
        List<LinkSpan> spans = new ArrayList<>();
        Matcher matcher = LINK.matcher(text);
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            while (end > start && ".,;:!?)]}'\"".indexOf(text.charAt(end - 1)) >= 0) {
                end--;
            }
            if (end - start > 4) {
                String url = text.substring(start, end);
                spans.add(new LinkSpan(start, end, url.regionMatches(true, 0, "www.", 0, 4) ? "https://" + url : url));
            }
        }
        return spans;
    }

    private final int[] asciiWidths = new int[256];

    private int charWidth(char c) {
        if (c < 256) {
            int cached = asciiWidths[c];
            if (cached == 0) {
                cached = Math.max(1, font.width(String.valueOf(c)));
                asciiWidths[c] = cached;
            }
            return cached;
        }
        return Math.max(1, font.width(String.valueOf(c)));
    }

    private List<int[]> wrap(String s, int maxWidth) {
        List<int[]> result = new ArrayList<>();
        int paragraphStart = 0;
        while (true) {
            int newline = s.indexOf('\n', paragraphStart);
            int paragraphEnd = newline < 0 ? s.length() : newline;
            if (paragraphEnd == paragraphStart) {
                result.add(new int[]{paragraphStart, paragraphStart});
            }
            int lineStart = paragraphStart;
            while (lineStart < paragraphEnd) {
                int width = 0;
                int lastSpace = -1;
                int i = lineStart;
                while (i < paragraphEnd) {
                    char c = s.charAt(i);
                    int cw = charWidth(c);
                    if (width + cw > maxWidth && i > lineStart) {
                        break;
                    }
                    width += cw;
                    if (c == ' ') {
                        lastSpace = i;
                    }
                    i++;
                }
                if (i >= paragraphEnd) {
                    result.add(new int[]{lineStart, paragraphEnd});
                    break;
                }
                if (lastSpace > lineStart) {
                    result.add(new int[]{lineStart, lastSpace});
                    lineStart = lastSpace + 1;
                } else {
                    result.add(new int[]{lineStart, i});
                    lineStart = i;
                }
            }
            if (newline < 0) {
                break;
            }
            paragraphStart = newline + 1;
        }
        return result;
    }

    private int screenTop(int rowTop) {
        return viewBottom - (contentHeight - rowTop) + scrollPx;
    }

    private void drawIcon(GuiGraphicsExtractor g, String[] icon, int px, int py, int color) {
        for (int row = 0; row < icon.length; row++) {
            for (int col = 0; col < icon[row].length(); col++) {
                if (icon[row].charAt(col) == '#') {
                    g.fill(px + col, py + row, px + col + 1, py + row + 1, color);
                }
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        paint(graphics, mouseX, mouseY, partialTick);
    }

    public void paint(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        hoverLinkMsg = null;
        hoverLinkSpan = -1;
        for (Hit hit : hits) {
            if (hit.action() == A_LINK && hit.contains(mouseX, mouseY)) {
                hoverLinkMsg = hit.msg();
                hoverLinkSpan = hit.span();
                break;
            }
        }
        List<Hit> swap = previousHits;
        previousHits = hits;
        hits = swap;
        hits.clear();
        modalHits.clear();

        int inputH = inputHeight();
        inputTop = bottom - inputH;
        int bannerH = bannersHeight();
        viewTop = top + TOP_BAR;
        viewBottom = inputTop - bannerH - 4;
        int viewH = Math.max(0, viewBottom - viewTop);
        lastViewHeight = viewH;
        int maxScroll = Math.max(0, contentHeight - viewH);
        scrollPx = Math.max(0, Math.min(scrollPx, maxScroll));

        boolean modalOpen = pinsOpen;
        drawTopBar(graphics, mouseX, mouseY);

        Msg hovered = null;
        if (!modalOpen && mouseX >= x && mouseX < x + w && mouseY >= viewTop && mouseY < viewBottom) {
            for (Msg m : msgs) {
                int mt = screenTop(rows.get(m.firstRow).top);
                if (mouseY >= mt && mouseY < mt + m.height) {
                    hovered = m;
                    break;
                }
            }
        }
        if (confirmDeleteId != null && (hovered == null || !confirmDeleteId.equals(hovered.line.id()))) {
            confirmDeleteId = null;
        }

        long sinceFlash = System.currentTimeMillis() - flashStart;
        boolean flashLit = sinceFlash >= 300 && sinceFlash < 600;
        if (flashId != null && flashLit) {
            for (Msg m : msgs) {
                if (flashId.equals(m.line.id())) {
                    int rowTop = screenTop(rows.get(m.firstRow).top);
                    int y0 = Math.max(viewTop, rowTop);
                    int y1 = Math.min(viewBottom, rowTop + m.height - 2);
                    if (y1 > y0) {
                        graphics.fill(x, y0, x + w, y1, 0x66B4B4B4);
                    }
                }
            }
        }

        missingHovered = false;
        boolean clipped = GuiImages.clipBegin(graphics, x, viewTop, x + w, viewBottom);
        for (Row row : rows) {
            int sy = screenTop(row.top);
            boolean fullyVisible = sy >= viewTop && sy + row.height <= viewBottom;
            boolean overlaps = sy < viewBottom && sy + row.height > viewTop;
            if (clipped ? !overlaps : !fullyVisible) {
                continue;
            }
            drawRow(graphics, row, sy, mouseX, mouseY, partialTick);
        }
        for (Msg m : msgs) {
            drawToolbar(graphics, m, m == hovered, mouseX, mouseY);
        }
        if (clipped) {
            GuiImages.clipEnd(graphics);
        }

        if (contentHeight > viewH && viewH > 0) {
            int thumb = Math.max(10, viewH * viewH / contentHeight);
            int thumbTop = viewTop + (viewH - thumb) * (maxScroll - scrollPx) / Math.max(1, maxScroll);
            graphics.fill(x + w + 2, viewTop, x + w + 4, viewBottom, 0x44FFFFFF);
            graphics.fill(x + w + 2, thumbTop, x + w + 4, thumbTop + thumb, 0xCCFFFFFF);
            thumbTopY = thumbTop;
            thumbHeight = thumb;
        } else {
            thumbHeight = 0;
        }

        drawBanners(graphics);
        drawInput(graphics, mouseX, mouseY);
        if (missingHovered) {
            HomeStyle.tip(graphics, font, "Photos are not carried across instances", null, mouseX, mouseY,
                    x + w, viewBottom);
        }
    }

    public void drawPinsOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int screenW, int screenH) {
        if (!pinsOpen) {
            return;
        }
        graphics.fill(0, 0, screenW, screenH, MODAL_DIM);
        drawPinsModal(graphics, mouseX, mouseY);
    }

    private void drawTopBar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int count = 0;
        for (TranscriptLine line : lines) {
            if (line.pinnedAt() > 0) {
                count++;
            }
        }
        String label = count > 0 ? String.valueOf(count) : "";
        SocialService service = SocialService.get();
        String key = service.chatKey(conversationKey);
        boolean muted = service.isMuted(key);
        String muteWord = key == null || !service.mayMuteChats() ? "" : muted ? "Muted" : "Mute";
        int labelWidth = label.isEmpty() ? 0 : font.width(label) + 3;
        int bx = x + w - ICON - 2 - labelWidth;
        String title = party ? "Guild" : (otherName == null || otherName.isEmpty() ? "Chat" : otherName);
        int searchX = bx - 10 - font.width("Search");
        int muteX = muteWord.isEmpty() ? searchX : searchX - 10 - font.width(muteWord);
        int titleRoom = Math.max(10, muteX - 6 - x);
        while (title.length() > 1 && font.width(title) > titleRoom) {
            title = title.substring(0, title.length() - 1);
        }
        g.text(font, title, x, top + 2, WHITE, true);
        boolean over = !pinsOpen && mouseX >= bx - 2 && mouseX < x + w && mouseY >= top && mouseY < top + TOP_BAR;
        int color = pinsOpen || over ? YELLOW : (count > 0 ? GOLD : GRAY);
        drawIcon(g, ICON_PIN, bx, top + 1, color);
        if (!label.isEmpty()) {
            g.text(font, label, bx + ICON + 3, top + 2, color, false);
        }
        hits.add(new Hit(bx - 2, top, x + w - bx + 2, TOP_BAR, A_OPEN_PIN, null, null, -1));
        boolean overSearch = !pinsOpen && mouseX >= searchX - 3 && mouseX < bx - 4 && mouseY >= top && mouseY < top + TOP_BAR;
        g.text(font, "Search", searchX, top + 2, overSearch ? YELLOW : GRAY, false);
        hits.add(new Hit(searchX - 3, top, font.width("Search") + 6, TOP_BAR, A_SEARCH, null, null, -1));
        if (!muteWord.isEmpty()) {
            boolean overMute = !pinsOpen && mouseX >= muteX - 3 && mouseX < searchX - 4 && mouseY >= top && mouseY < top + TOP_BAR;
            g.text(font, muteWord, muteX, top + 2, overMute ? YELLOW : muted ? GOLD : GRAY, false);
            hits.add(new Hit(muteX - 3, top, font.width(muteWord) + 6, TOP_BAR, A_MUTE, null, key, -1));
        }
    }

    private void drawRow(GuiGraphicsExtractor g, Row row, int sy, int mouseX, int mouseY, float partialTick) {
        switch (row.kind) {
            case DAY:
            case UNREAD: {
                boolean unread = row.kind == Kind.UNREAD;
                int color = unread ? RED : GRAY;
                int textWidth = font.width(row.label);
                int cx = x + w / 2;
                g.fill(x + 6, sy + 6, cx - textWidth / 2 - 5, sy + 7, color);
                g.fill(cx + textWidth / 2 + 5, sy + 6, x + w - 6, sy + 7, color);
                g.text(font, row.label, cx - textWidth / 2, sy + 2, color, false);
            } break;
            case NAME: drawNameRow(g, row.msg, sy, mouseX, mouseY, partialTick); break;
            case PAD_TOP: {
                if (discord()) {
                    break;
                }
                Msg m = row.msg;
                int bubble = m.mine ? MINE_BUBBLE : THEIRS_BUBBLE;
                int bx0 = x + m.bx0;
                int bx1 = x + m.bx1;
                g.fill(bx0 + 2, sy, bx1 - 2, sy + 1, bubble);
                g.fill(bx0 + 1, sy + 1, bx1 - 1, sy + 2, bubble);
                if (m.showHeader) {
                    if (m.right) {
                        g.fill(bx1 - 2, sy, bx1 + 2, sy + 1, bubble);
                    } else {
                        g.fill(bx0 - 2, sy, bx0 + 2, sy + 1, bubble);
                    }
                    if (m.right) {
                        g.fill(bx1 - 1, sy + 1, bx1 + 1, sy + 2, bubble);
                    } else {
                        g.fill(bx0 - 1, sy + 1, bx0 + 1, sy + 2, bubble);
                    }
                }
            } break;
            case QUOTE: {
                Msg m = row.msg;
                int bubble = m.mine ? MINE_BUBBLE : THEIRS_BUBBLE;
                int bx0 = x + m.bx0;
                if (!discord()) {
                    g.fill(bx0, sy, x + m.bx1, sy + LINE_H, bubble);
                }
                g.fill(bx0 + 3, sy + 1, bx0 + 5, sy + LINE_H - 1, LIGHT_GRAY);
                g.text(font, m.quote, bx0 + PAD_X + 3, sy + 1, LIGHT_GRAY, false);
                if (m.line.replyId() != null) {
                    hits.add(new Hit(bx0, sy, m.bx1 - m.bx0, LINE_H, A_QUOTE, m, m.line.replyId(), -1));
                }
            } break;
            case IMAGE: {
                Msg m = row.msg;
                int bubble = m.mine ? MINE_BUBBLE : THEIRS_BUBBLE;
                int bx0 = x + m.bx0;
                if (!discord()) {
                    g.fill(bx0, sy, x + m.bx1, sy + row.height, bubble);
                }
                int ix = bx0 + PAD_X;
                if (m.missingName != null) {
                    g.text(font, "\u00a7n" + m.missingName, ix, sy + 1, LINK_COLOR, false);
                    if (!pinsOpen && mouseX >= ix && mouseX < ix + m.imageW && mouseY >= Math.max(sy, viewTop)
                            && mouseY < Math.min(sy + LINE_H, viewBottom)) {
                        missingHovered = true;
                    }
                    break;
                }
                GuiImages.Tex tex = ChatImages.texture(m.line.imageId(), m.imageW, m.imageH);
                if (!GuiImages.draw(g, tex, ix, sy + 1, m.imageW, m.imageH)) {
                    g.fill(ix, sy + 1, ix + m.imageW, sy + 1 + m.imageH, 0xFF222222);
                    String note = tex == null ? "Loading picture..." : "Picture";
                    g.text(font, note, ix + (m.imageW - font.width(note)) / 2, sy + 1 + m.imageH / 2 - 4, GRAY, false);
                }
                hits.add(new Hit(ix, sy + 1, m.imageW, m.imageH, A_ZOOM, m, m.line.imageId(), -1));
            } break;
            case TEXT: {
                Msg m = row.msg;
                int bubble = m.mine ? MINE_BUBBLE : THEIRS_BUBBLE;
                int bx0 = x + m.bx0;
                if (!discord()) {
                    g.fill(bx0, sy, x + m.bx1, sy + LINE_H, bubble);
                }
                int[] range = m.ranges.get(row.textIndex);
                drawSelection(g, m, range, bx0 + PAD_X, sy);
                drawTextLine(g, m, range[0], range[1], bx0 + PAD_X, sy + 1, mouseX, mouseY, m.pending ? GRAY : WHITE);
            } break;
            case PAD_BOTTOM: {
                if (discord()) {
                    break;
                }
                int bubble = row.msg.mine ? MINE_BUBBLE : THEIRS_BUBBLE;
                int bx0 = x + row.msg.bx0;
                int bx1 = x + row.msg.bx1;
                g.fill(bx0 + 1, sy, bx1 - 1, sy + 1, bubble);
                g.fill(bx0 + 2, sy + 1, bx1 - 2, sy + 2, bubble);
            } break;
            case SEEN: {
                int seenWidth = font.width("Seen");
                g.text(font, "Seen", x + row.msg.bx1 - seenWidth, sy + 1, GRAY, false);
            } break;
            default: {
            } break;
        }
    }

    private void drawNameRow(GuiGraphicsExtractor g, Msg m, int sy, int mouseX, int mouseY, float partialTick) {
        if (m.head != null) {
            PlayerHeadIcon icon = heads.computeIfAbsent(m.head, uuid -> new PlayerHeadIcon(0, 0, uuid, m.name, Presence.OFFLINE, false, false));
            icon.moveTo(m.right ? x + w - HEAD : x, sy);
            icon.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        int nameWidth = font.width(m.name);
        int timeWidth = font.width(m.time);
        int total = nameWidth + 6 + timeWidth;
        int startX = m.right ? x + m.bx1 - total : x + m.bx0;
        if (m.right) {
            g.text(font, m.time, startX, sy + 1, GRAY, false);
            g.text(font, m.name, startX + timeWidth + 6, sy + 1, WHITE, true);
        } else {
            g.text(font, m.name, startX, sy + 1, WHITE, true);
            g.text(font, m.time, startX + nameWidth + 6, sy + 1, GRAY, false);
        }
    }

    private void drawToolbar(GuiGraphicsExtractor g, Msg m, boolean hovered, int mouseX, int mouseY) {
        boolean pinned = m.line.pinnedAt() > 0;
        if (!m.hasId || (!hovered && !pinned)) {
            return;
        }
        int padRowIndex = m.firstRow + (m.showHeader ? 1 : 0);
        int ty = screenTop(rows.get(padRowIndex).top) + 1;
        if (ty < viewTop || ty + ICON > viewBottom) {
            return;
        }
        List<Integer> kinds = new ArrayList<>();
        if (hovered) {
            if (m.mine) {
                kinds.add(A_EDIT);
                kinds.add(A_DELETE);
            } else {
                kinds.add(A_REPLY);
            }
        }
        kinds.add(A_PIN);
        int totalWidth = kinds.size() * (ICON + 2) - 2;
        int tx = m.right ? x + m.bx0 - 3 - totalWidth : x + m.bx1 + 3;
        boolean confirming = m.line.id().equals(confirmDeleteId);
        if (hovered && !m.showHeader && !confirming) {
            if (m.right) {
                g.text(font, m.time, tx - 4 - font.width(m.time), ty + 1, GRAY, false);
            } else {
                g.text(font, m.time, tx + totalWidth + 4, ty + 1, GRAY, false);
            }
        }
        for (int action : kinds) {
            boolean over = mouseX >= tx && mouseX < tx + ICON && mouseY >= ty && mouseY < ty + ICON;
            String[] icon;
            int color;
            switch (action) {
                case A_EDIT: {
                    icon = ICON_PENCIL;
                    color = over ? YELLOW : GRAY;
                } break;
                case A_DELETE: {
                    icon = ICON_TRASH;
                    color = confirming ? RED : (over ? YELLOW : GRAY);
                } break;
                case A_REPLY: {
                    icon = ICON_REPLY;
                    color = over ? YELLOW : GRAY;
                } break;
                default: {
                    icon = ICON_PIN;
                    color = pinned ? (over ? YELLOW : GOLD) : (over ? YELLOW : GRAY);
                } break;
            }
            drawIcon(g, icon, tx, ty, color);
            hits.add(new Hit(tx - 1, ty - 1, ICON + 2, ICON + 2, action, m, null, -1));
            if (action == A_DELETE && confirming) {
                g.text(font, "Sure?", tx - 4 - font.width("Sure?"), ty, RED, false);
            }
            tx += ICON + 2;
        }
    }

    private void drawTextLine(GuiGraphicsExtractor g, Msg m, int start, int end, int px, int py, int mouseX, int mouseY, int textColor) {
        int cursor = start;
        int cx = px;
        for (int spanIndex = 0; spanIndex < m.links.size(); spanIndex++) {
            LinkSpan span = m.links.get(spanIndex);
            if (span.end() <= start || span.start() >= end) {
                continue;
            }
            int a = Math.max(start, span.start());
            int b = Math.min(end, span.end());
            if (a > cursor) {
                String plain = m.shown.substring(cursor, a);
                g.text(font, plain, cx, py, textColor, true);
                cx += font.width(plain);
            }
            String linkText = m.shown.substring(a, b);
            int linkWidth = font.width(linkText);
            boolean hot = m == hoverLinkMsg && spanIndex == hoverLinkSpan;
            int color = hot ? YELLOW : LINK_COLOR;
            g.text(font, linkText, cx, py, color, true);
            g.fill(cx, py + 9, cx + linkWidth, py + 10, color);
            hits.add(new Hit(cx, py - 1, linkWidth, LINE_H, A_LINK, m, span.url(), spanIndex));
            cx += linkWidth;
            cursor = b;
        }
        if (cursor < end) {
            g.text(font, m.shown.substring(cursor, end), cx, py, textColor, true);
        }
    }

    private void drawSelection(GuiGraphicsExtractor g, Msg m, int[] range, int px, int sy) {
        if (msgAnchor == null || msgEnd == null) {
            return;
        }
        MsgPos a = msgAnchor;
        MsgPos b = msgEnd;
        if (a.msg() > b.msg() || (a.msg() == b.msg() && a.ch() > b.ch())) {
            MsgPos swap = a;
            a = b;
            b = swap;
        }
        int index = msgs.indexOf(m);
        if (index < a.msg() || index > b.msg()) {
            return;
        }
        int from = index == a.msg() ? a.ch() : 0;
        int to = index == b.msg() ? b.ch() : m.shown.length();
        int s = Math.max(range[0], from);
        int e = Math.min(range[1], to);
        if (e <= s && !(from <= range[0] && to >= range[1] && range[0] == range[1])) {
            return;
        }
        int x0 = px + font.width(m.shown.substring(range[0], Math.max(range[0], s)));
        int x1 = x0 + Math.max(2, font.width(m.shown.substring(Math.max(range[0], s), Math.max(Math.max(range[0], s), e))));
        g.fill(x0, sy, x1, sy + LINE_H, SELECTION);
    }

    private void drawBanners(GuiGraphicsExtractor g) {
        int by = inputTop - 12;
        if (editingId != null) {
            g.text(font, "Editing your message - press Esc to cancel", x, by + 1, YELLOW, false);
            by -= 12;
        }
        if (replyTo != null) {
            String label = fit("Replying to " + replyTo.author() + ": " + replyTo.text().replace('\n', ' '), inputWidth() - 14);
            g.text(font, label, x, by + 1, LIGHT_GRAY, false);
            int cx = x + inputWidth() - 8;
            g.text(font, "x", cx, by + 1, GRAY, false);
            hits.add(new Hit(cx - 2, by, 10, 11, A_CANCEL_REPLY, null, null, -1));
            by -= 12;
        }
        if (attachment != null) {
            int top = by - 40;
            GuiImages.Tex preview = ChatImages.fileThumbnail(attachment);
            double scale = GuiImages.guiScale();
            int pw = preview == null ? 80 : Math.max(8, (int) Math.round(preview.width() / scale));
            int ph = preview == null ? 45 : Math.max(8, (int) Math.round(preview.height() / scale));
            if (!GuiImages.draw(g, preview, x, top + 2, pw, ph)) {
                g.fill(x, top + 2, x + pw, top + 2 + ph, 0xFF222222);
                g.text(font, "...", x + pw / 2 - 4, top + 2 + ph / 2 - 4, GRAY, false);
            }
            int boxSize = 11;
            int bx0 = x + pw - boxSize;
            int by0 = top + 2;
            g.fill(bx0, by0, bx0 + boxSize, by0 + boxSize, 0xAA000000);
            int glyphInk = 5;
            int pad = (boxSize - glyphInk) / 2;
            g.text(font, "x", bx0 + pad, by0 + pad - 2, WHITE, false);
            hits.add(new Hit(bx0, by0, boxSize, boxSize, A_REMOVE_PICTURE, null, null, -1));
        }
    }

    private void drawInput(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int ih = inputHeight();
        int iw = inputWidth();
        int iy = inputTop;
        typingWish = !pinsOpen && mouseX >= x && mouseX < x + iw && mouseY >= iy && mouseY < iy + ih;
        HomeStyle.field(g, x, iy, iw, ih, focused);

        String content = text.toString();
        List<int[]> ranges = wrap(content, inputTextWidth());
        int caretLine = lineOfCaret(ranges);
        int visibleLines = Math.min(MAX_INPUT_LINES, ranges.size());
        if (caretLine < inputScrollLine) {
            inputScrollLine = caretLine;
        }
        if (caretLine >= inputScrollLine + visibleLines) {
            inputScrollLine = caretLine - visibleLines + 1;
        }
        inputScrollLine = Math.max(0, Math.min(inputScrollLine, Math.max(0, ranges.size() - visibleLines)));

        if (content.isEmpty()) {
            g.text(font, party ? "Message the guild" : "Message " + otherName, x + PAD_X, iy + inputPad(), 0xFF707070, false);
        }
        int selStart = hasSelection() ? Math.min(selAnchor, caret) : 0;
        int selEnd = hasSelection() ? Math.max(selAnchor, caret) : 0;
        for (int i = 0; i < visibleLines; i++) {
            int[] range = ranges.get(inputScrollLine + i);
            int ly = iy + inputPad() + i * LINE_H;
            if (hasSelection() && selEnd > range[0] && selStart < range[1] + 1) {
                int s = Math.max(range[0], selStart);
                int e = Math.min(range[1], selEnd);
                int x0 = x + PAD_X + font.width(content.substring(range[0], s));
                int x1 = x0 + Math.max(2, font.width(content.substring(s, Math.max(s, e))));
                g.fill(x0, ly - 1, x1, ly + 9, SELECTION);
            }
            g.text(font, content.substring(range[0], range[1]), x + PAD_X, ly, WHITE, true);
        }
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            int[] range = ranges.get(caretLine);
            int caretX = x + PAD_X + font.width(content.substring(range[0], Math.min(caret, range[1])));
            int caretY = iy + inputPad() + (caretLine - inputScrollLine) * LINE_H;
            g.fill(caretX, caretY - 1, caretX + 1, caretY + 9, WHITE);
        }
    }

    private int lineOfCaret(List<int[]> ranges) {
        int found = 0;
        for (int i = 0; i < ranges.size(); i++) {
            if (ranges.get(i)[0] <= caret && caret <= ranges.get(i)[1]) {
                found = i;
            }
        }
        return found;
    }

    private List<TranscriptLine> pinnedLines() {
        List<TranscriptLine> pinned = new ArrayList<>();
        for (TranscriptLine line : lines) {
            if (line.pinnedAt() > 0) {
                pinned.add(line);
            }
        }
        pinned.sort((a, b) -> Long.compare(b.pinnedAt(), a.pinnedAt()));
        return pinned;
    }

    private void drawPinsModal(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int mx0 = x + 10;
        int mx1 = x + w - 10;
        int my0 = viewTop + 2;
        int my1 = Math.max(my0 + 60, viewBottom - 2);
        boolean wantHand = false;

        List<TranscriptLine> pinned = search == null ? pinnedLines() : searchResults();
        String heading = search == null ? "Pinned messages (" + pinned.size() + ")"
                : "Search: " + search + "_" + (search.isEmpty() ? "" : "  (" + pinned.size() + ")");
        g.text(font, font.plainSubstrByWidth(heading, mx1 - mx0 - 24), mx0 + 6, my0 + 5, WHITE, true);
        boolean overClose = mouseX >= mx1 - 14 && mouseX < mx1 - 2 && mouseY >= my0 + 2 && mouseY < my0 + 14;
        g.text(font, "x", mx1 - 10, my0 + 5, overClose ? YELLOW : GRAY, false);
        modalHits.add(new Hit(mx1 - 14, my0 + 2, 12, 12, A_CLOSE_MODAL, null, null, -1));
        wantHand |= overClose;

        if (pinned.isEmpty()) {
            pinThumbHeight = 0;
            g.text(font, search == null ? "Nothing is pinned yet - hover a message and click its pin."
                    : search.isEmpty() ? "Type to search this chat." : "No messages found.", mx0 + 6, my0 + 22, GRAY, false);
            return;
        }
        int textWidth = Math.max(40, mx1 - mx0 - 36);
        int listTop = my0 + 20;
        int listBottom = my1 - 2;
        int listH = Math.max(1, listBottom - listTop);
        List<List<int[]>> wraps = new ArrayList<>();
        List<String> shownTexts = new ArrayList<>();
        List<Integer> heights = new ArrayList<>();
        int contentH = 0;
        for (TranscriptLine line : pinned) {
            String shown = SocialService.get().filtered(line.text()).replace('\u00a7', '\u00b7');
            List<int[]> wrapped = wrap(shown, textWidth);
            int bodyLines = wrapped.size() + (line.imageId() != null ? 1 : 0);
            int entryHeight = (search == null ? 2 : 1) * LINE_H + bodyLines * LINE_H + 8;
            shownTexts.add(shown);
            wraps.add(wrapped);
            heights.add(entryHeight);
            contentH += entryHeight;
        }
        int maxPinScroll = Math.max(0, contentH - listH);
        pinScroll = Math.max(0, Math.min(pinScroll, maxPinScroll));

        if (maxPinScroll > 0) {
            int thumb = Math.max(10, listH * listH / contentH);
            int thumbTop = listTop + (listH - thumb) * pinScroll / Math.max(1, maxPinScroll);
            pinTrackX = mx1 + 2;
            pinTrackTop = listTop;
            pinTrackBottom = listBottom;
            pinThumbTop = thumbTop;
            pinThumbHeight = thumb;
            g.fill(pinTrackX, listTop, pinTrackX + 2, listBottom, 0x44FFFFFF);
            g.fill(pinTrackX, thumbTop, pinTrackX + 2, thumbTop + thumb, 0xCCFFFFFF);
        } else {
            pinThumbHeight = 0;
        }

        boolean clipped = GuiImages.clipBegin(g, mx0, listTop, mx1, listBottom);
        int ey = listTop - pinScroll;
        for (int i = 0; i < pinned.size(); i++) {
            TranscriptLine line = pinned.get(i);
            int entryHeight = heights.get(i);
            int entryTop = ey;
            ey += entryHeight;
            boolean overlaps = entryTop < listBottom && entryTop + entryHeight > listTop;
            boolean fullyVisible = entryTop >= listTop && entryTop + entryHeight <= listBottom;
            if (clipped ? !overlaps : !(fullyVisible || (entryHeight > listH && overlaps))) {
                continue;
            }
            String shown = shownTexts.get(i);
            List<int[]> wrapped = wraps.get(i);
            int hitTop = Math.max(listTop, entryTop - 2);
            int hitBottom = Math.min(listBottom, entryTop + entryHeight - 2);
            boolean overEntry = mouseX >= mx0 && mouseX < mx1 && mouseY >= hitTop && mouseY < hitBottom;
            if (overEntry) {
                g.fill(mx0, hitTop, mx1, hitBottom, 0x44AAAAAA);
                wantHand = true;
            }
            String author = line.outgoing() ? PlayerIdentity.localUsername()
                    : (line.authorName() == null || line.authorName().isEmpty() ? otherName : line.authorName());
            ZonedDateTime sent = Instant.ofEpochMilli(line.atMillis()).atZone(ZoneId.systemDefault());
            g.text(font, author, mx0 + 6, entryTop, WHITE, true);
            g.text(font, STAMP_FORMAT.format(sent), mx0 + 12 + font.width(author), entryTop, GRAY, false);
            if (search == null) {
                String by = "Pinned" + (line.pinnedBy() == null ? "" : " by " + line.pinnedBy()) + " - "
                        + STAMP_FORMAT.format(Instant.ofEpochMilli(line.pinnedAt()).atZone(ZoneId.systemDefault()));
                g.text(font, by, mx0 + 6, entryTop + LINE_H, GOLD, false);
            }
            int ly = entryTop + (search == null ? 2 : 1) * LINE_H + 1;
            if (line.imageId() != null) {
                g.text(font, "[Screenshot]", mx0 + 6, ly, LINK_COLOR, false);
                ly += LINE_H;
            }
            for (int[] range : wrapped) {
                g.text(font, shown.substring(range[0], range[1]), mx0 + 6, ly, LIGHT_GRAY, false);
                ly += LINE_H;
            }
            if (search == null) {
                boolean overUnpin = mouseX >= mx1 - 18 && mouseX < mx1 - 6 && mouseY >= entryTop - 1 && mouseY < entryTop + 11
                        && mouseY >= listTop && mouseY < listBottom;
                drawIcon(g, ICON_PIN, mx1 - 16, entryTop, overUnpin ? RED : GOLD);
                int unpinTop = Math.max(listTop, entryTop - 1);
                int unpinBottom = Math.min(listBottom, entryTop + 11);
                if (unpinBottom > unpinTop) {
                    modalHits.add(new Hit(mx1 - 18, unpinTop, 14, unpinBottom - unpinTop, A_UNPIN, null, line.id(), -1));
                }
            }
            if (hitBottom > hitTop) {
                modalHits.add(new Hit(mx0, Math.max(listTop, entryTop), mx1 - mx0 - 20,
                        Math.min(listBottom, entryTop + entryHeight) - Math.max(listTop, entryTop), A_JUMP, null, line.id(), -1));
            }
            int sepY = entryTop + entryHeight - 3;
            if (sepY >= listTop && sepY < listBottom) {
                g.fill(mx0 + 6, sepY, mx1 - 6, sepY + 1, 0x44FFFFFF);
            }
        }
        if (clipped) {
            GuiImages.clipEnd(g);
        }
    }

    private void openSearch() {
        search = "";
        pinsOpen = true;
        pinScroll = 0;
    }

    private List<TranscriptLine> searchResults() {
        List<TranscriptLine> found = new ArrayList<>();
        String wanted = search.toLowerCase(java.util.Locale.ROOT);
        if (wanted.isEmpty()) {
            return found;
        }
        for (int i = lines.size() - 1; i >= 0 && found.size() < 100; i--) {
            if (SocialService.get().filtered(lines.get(i).text()).toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
                found.add(lines.get(i));
            }
        }
        return found;
    }

    private void scrollToMessage(String id) {
        for (Msg m : msgs) {
            if (id != null && id.equals(m.line.id())) {
                int t = rows.get(m.firstRow).top;
                int viewH = Math.max(1, viewBottom - viewTop);
                int target = viewTop + viewH / 2 - m.height / 2 - viewBottom + contentHeight - t;
                scrollPx = Math.max(0, Math.min(Math.max(0, contentHeight - viewH), target));
                flashId = id;
                flashStart = System.currentTimeMillis();
                return;
            }
        }
    }

    private boolean hasSelection() {
        return selAnchor >= 0 && selAnchor != caret;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pinsOpen) {
            if (button == 0 && pinThumbHeight > 0 && mouseX >= pinTrackX - 3 && mouseX < pinTrackX + 8
                    && mouseY >= pinTrackTop && mouseY < pinTrackBottom) {
                pinGrab = mouseY >= pinThumbTop && mouseY < pinThumbTop + pinThumbHeight
                        ? (int) mouseY - pinThumbTop : pinThumbHeight / 2;
                draggingPinScrollbar = true;
                scrollPinsToHandle(mouseY);
                return true;
            }
            for (Hit hit : modalHits) {
                if (!hit.contains(mouseX, mouseY)) {
                    continue;
                }
                switch (hit.action()) {
                    case A_CLOSE_MODAL: pinsOpen = false; break;
                    case A_UNPIN: actions.pin(hit.data(), false); break;
                    case A_JUMP: {
                        pinsOpen = false;
                        scrollToMessage(hit.data());
                    } break;
                    default: {
                    } break;
                }
                return true;
            }
            pinsOpen = false;
            return true;
        }
        if (button != 0) {
            return false;
        }
        if (thumbHeight > 0 && mouseX >= x + w && mouseX < x + w + 8 && mouseY >= viewTop && mouseY < viewBottom) {
            if (mouseY >= thumbTopY && mouseY < thumbTopY + thumbHeight) {
                scrollGrab = (int) mouseY - thumbTopY;
            } else {
                scrollGrab = thumbHeight / 2;
            }
            draggingScrollbar = true;
            scrollToHandle(mouseY);
            return true;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.action() == A_LINK || !hit.contains(mouseX, mouseY)) {
                continue;
            }
            boolean outsideView = (mouseY < viewTop || mouseY >= viewBottom)
                    && hit.action() != A_OPEN_PIN && hit.action() != A_SEARCH && hit.action() != A_MUTE && hit.action() != A_CANCEL_REPLY && hit.action() != A_REMOVE_PICTURE;
            if (outsideView) {
                continue;
            }
            switch (hit.action()) {
                case A_MUTE: SocialService.get().toggleMute(hit.data()); break;
                case A_SEARCH: openSearch(); break;
                case A_OPEN_PIN: {
                    search = null;
                    pinsOpen = true;
                    pinScroll = 0;
                } break;
                case A_EDIT: startEdit(hit.msg()); break;
                case A_DELETE: {
                    String id = hit.msg().line.id();
                    if (id.equals(confirmDeleteId)) {
                        confirmDeleteId = null;
                        actions.delete(id);
                    } else {
                        confirmDeleteId = id;
                    }
                } break;
                case A_REPLY: {
                    TranscriptLine line = hit.msg().line;
                    String snippet = Compat.isBlank(line.text()) && line.imageId() != null ? "(screenshot)" : line.text();
                    replyTo = new ChatPayload.Reply(line.id(), hit.msg().name, snippet.length() > 100 ? snippet.substring(0, 100) : snippet);
                    focused = true;
                } break;
                case A_PIN: actions.pin(hit.msg().line.id(), hit.msg().line.pinnedAt() == 0); break;
                case A_QUOTE: scrollToMessage(hit.data()); break;
                case A_ZOOM: actions.openImage(hit.data()); break;
                case A_CANCEL_REPLY: replyTo = null; break;
                case A_REMOVE_PICTURE: attachment = null; break;
                default: {
                } break;
            }
            return true;
        }

        if (mouseX >= x && mouseX < x + inputWidth() && mouseY >= inputTop && mouseY < bottom) {
            focused = true;
            clearMessageSelection();
            placeCaretAt(mouseX, mouseY);
            selAnchor = caret;
            draggingInput = true;
            return true;
        }

        if (mouseX >= x && mouseX < x + w && mouseY >= viewTop && mouseY < viewBottom) {
            confirmDeleteId = null;
            MsgPos pos = positionAt(mouseX, mouseY);
            pressedLink = null;
            for (Hit hit : hits) {
                if (hit.action() == A_LINK && hit.contains(mouseX, mouseY)) {
                    pressedLink = hit.data();
                    break;
                }
            }
            if (pos != null) {
                msgAnchor = pos;
                msgEnd = pos;
                draggingMessages = true;
                dragged = false;
                pressX = mouseX;
                pressY = mouseY;
                focused = false;
                return true;
            }
            clearMessageSelection();
        }
        return false;
    }

    private void scrollToHandle(double mouseY) {
        int viewH = Math.max(1, viewBottom - viewTop);
        int maxScroll = Math.max(0, contentHeight - viewH);
        int travel = Math.max(1, viewH - thumbHeight);
        double handleTop = Math.max(0, Math.min(travel, mouseY - scrollGrab - viewTop));
        scrollPx = (int) Math.round(maxScroll - handleTop / travel * maxScroll);
        scrollPx = Math.max(0, Math.min(maxScroll, scrollPx));
    }

    private void scrollPinsToHandle(double mouseY) {
        int trackH = Math.max(1, pinTrackBottom - pinTrackTop);
        int travel = Math.max(1, trackH - pinThumbHeight);
        int contentH = 0;
        for (TranscriptLine line : pinnedLines()) {
            String shown = SocialService.get().filtered(line.text()).replace('\u00a7', '\u00b7');
            int bodyLines = wrap(shown, Math.max(40, (x + w - 10) - (x + 10) - 36)).size() + (line.imageId() != null ? 1 : 0);
            contentH += 2 * LINE_H + bodyLines * LINE_H + 8;
        }
        int maxPinScroll = Math.max(0, contentH - trackH);
        double handleTop = Math.max(0, Math.min(travel, mouseY - pinGrab - pinTrackTop));
        pinScroll = (int) Math.round(handleTop / travel * maxPinScroll);
    }

    public boolean mouseDragged(double mouseX, double mouseY) {
        if (draggingPinScrollbar) {
            scrollPinsToHandle(mouseY);
            return true;
        }
        if (draggingScrollbar) {
            scrollToHandle(mouseY);
            return true;
        }
        if (draggingInput) {
            placeCaretAt(mouseX, mouseY);
            return true;
        }
        if (draggingMessages) {
            if (Math.abs(mouseX - pressX) > 3 || Math.abs(mouseY - pressY) > 3) {
                dragged = true;
                pressedLink = null;
            }
            MsgPos pos = positionAt(mouseX, mouseY);
            if (pos != null) {
                msgEnd = pos;
            }
            return true;
        }
        return false;
    }

    public boolean mouseReleased(double mouseX, double mouseY) {
        boolean used = draggingInput || draggingMessages || draggingScrollbar || draggingPinScrollbar;
        draggingScrollbar = false;
        draggingPinScrollbar = false;
        if (draggingMessages) {
            if (!dragged) {
                clearMessageSelection();
                if (pressedLink != null) {
                    actions.openLink(pressedLink);
                }
            }
            pressedLink = null;
        }
        draggingInput = false;
        draggingMessages = false;
        return used;
    }

    private void clearMessageSelection() {
        msgAnchor = null;
        msgEnd = null;
        draggingMessages = false;
    }

    private MsgPos positionAt(double mouseX, double mouseY) {
        if (msgs.isEmpty()) {
            return null;
        }
        Msg target = null;
        for (Msg m : msgs) {
            int mt = screenTop(rows.get(m.firstRow).top);
            if (mouseY < mt) {
                target = target == null ? m : target;
                break;
            }
            if (mouseY < mt + m.height) {
                target = m;
                break;
            }
            target = m;
        }
        if (target == null) {
            return null;
        }
        int index = msgs.indexOf(target);
        int firstText = -1;
        int lastText = -1;
        for (int r = target.firstRow; r < rows.size() && rows.get(r).msg == target; r++) {
            if (rows.get(r).kind == Kind.TEXT) {
                if (firstText < 0) {
                    firstText = r;
                }
                lastText = r;
            }
        }
        if (firstText < 0) {
            return new MsgPos(index, 0);
        }
        int rowIndex = firstText;
        for (int r = firstText; r <= lastText; r++) {
            int rt = screenTop(rows.get(r).top);
            if (mouseY >= rt) {
                rowIndex = r;
            }
        }
        Row row = rows.get(rowIndex);
        int[] range = target.ranges.get(row.textIndex);
        double firstTextTop = screenTop(rows.get(firstText).top);
        double lastTextBottom = screenTop(rows.get(lastText).top) + LINE_H;
        if (mouseY < firstTextTop) {
            return new MsgPos(index, 0);
        }
        if (mouseY >= lastTextBottom) {
            return new MsgPos(index, target.shown.length());
        }
        int offset = (int) mouseX - (x + target.bx0 + PAD_X);
        int best = range[0];
        for (int i = range[0]; i <= range[1]; i++) {
            if (font.width(target.shown.substring(range[0], i)) <= offset + 2) {
                best = i;
            } else {
                break;
            }
        }
        return new MsgPos(index, best);
    }

    private String selectedMessageText() {
        if (msgAnchor == null || msgEnd == null) {
            return "";
        }
        MsgPos a = msgAnchor;
        MsgPos b = msgEnd;
        if (a.msg() > b.msg() || (a.msg() == b.msg() && a.ch() > b.ch())) {
            MsgPos swap = a;
            a = b;
            b = swap;
        }
        StringBuilder out = new StringBuilder();
        for (int i = a.msg(); i <= b.msg() && i < msgs.size(); i++) {
            String shown = msgs.get(i).shown;
            int from = i == a.msg() ? Math.min(a.ch(), shown.length()) : 0;
            int to = i == b.msg() ? Math.min(b.ch(), shown.length()) : shown.length();
            if (to > from) {
                if (out.length() > 0) {
                    out.append('\n');
                }
                out.append(shown, from, to);
            }
        }
        return out.toString();
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX < x || mouseX >= x + w || mouseY < viewTop || mouseY >= viewBottom) {
            return false;
        }
        if (pinsOpen) {
            pinScroll = Math.max(0, pinScroll + (amount > 0 ? -30 : 30));
            return true;
        }
        int maxScroll = Math.max(0, contentHeight - lastViewHeight);
        scrollPx = Math.max(0, Math.min(maxScroll, scrollPx + (amount > 0 ? 30 : -30)));
        return true;
    }

    private void placeCaretAt(double mouseX, double mouseY) {
        List<int[]> ranges = wrap(text.toString(), inputTextWidth());
        int visibleLines = Math.min(MAX_INPUT_LINES, ranges.size());
        int row = (int) Math.floor((mouseY - (inputTop + inputPad())) / LINE_H);
        int index = Math.max(0, Math.min(ranges.size() - 1, inputScrollLine + Math.max(0, Math.min(visibleLines - 1, row))));
        caret = caretInRange(ranges.get(index), (int) mouseX - (x + PAD_X));
    }

    private int caretInRange(int[] range, int offsetX) {
        String content = text.toString();
        int best = range[0];
        for (int i = range[0]; i <= range[1]; i++) {
            int width = font.width(content.substring(range[0], i));
            if (width <= offsetX + 2) {
                best = i;
            } else {
                break;
            }
        }
        return best;
    }

    private void startEdit(Msg m) {
        if (editingId == null) {
            stashedDraft = text.toString();
        }
        editingId = m.line.id();
        text.setLength(0);
        text.append(m.line.text());
        caret = text.length();
        selAnchor = -1;
        focused = true;
        confirmDeleteId = null;
    }

    public boolean cancelEdit() {
        if (editingId == null) {
            return false;
        }
        editingId = null;
        text.setLength(0);
        text.append(stashedDraft);
        stashedDraft = "";
        caret = text.length();
        selAnchor = -1;
        return true;
    }

    public void submit() {
        String message = text.toString().trim();
        if (editingId != null) {
            if (message.isEmpty()) {
                cancelEdit();
                return;
            }
            String id = editingId;
            cancelEdit();
            actions.edit(id, message);
            return;
        }
        if (message.isEmpty() && attachment == null) {
            return;
        }
        ChatPayload.Reply reply = replyTo;
        Path picture = attachment;
        replyTo = null;
        attachment = null;
        actions.send(message, reply, picture);
        text.setLength(0);
        caret = 0;
        selAnchor = -1;
        inputScrollLine = 0;
        scrollPx = 0;
    }

    private void deleteSelection() {
        if (hasSelection()) {
            int a = Math.min(selAnchor, caret);
            int b = Math.max(selAnchor, caret);
            text.delete(a, b);
            caret = a;
        }
        selAnchor = -1;
    }

    private void insert(String s) {
        deleteSelection();
        int room = MAX_LENGTH - text.length();
        if (room <= 0 || s.isEmpty()) {
            return;
        }
        if (s.length() > room) {
            s = s.substring(0, room);
        }
        text.insert(caret, s);
        caret += s.length();
    }

    private void copy(String s) {
        if (!s.isEmpty()) {
            Minecraft.getInstance().keyboardHandler.setClipboard(s);
        }
    }

    public boolean charTyped(int codepoint) {
        if (pinsOpen && search != null) {
            if (codepoint >= 32 && codepoint != 127 && search.length() < 60) {
                search += new String(Character.toChars(codepoint));
                pinScroll = 0;
            }
            return true;
        }
        if (!focused) {
            return false;
        }
        if (codepoint >= 32 && codepoint != 127) {
            insert(new String(Character.toChars(codepoint)));
        }
        return true;
    }

    private void moveCaret(int newCaret, boolean shift) {
        if (shift) {
            if (selAnchor < 0) {
                selAnchor = caret;
            }
        } else {
            selAnchor = -1;
        }
        caret = Math.max(0, Math.min(text.length(), newCaret));
    }

    public boolean keyPressed(int key, int modifiers) {
        boolean shift = (modifiers & MOD_SHIFT) != 0;
        boolean control = (modifiers & (MOD_CONTROL | MOD_SUPER)) != 0;

        if (key == KEY_ESCAPE) {
            if (pinsOpen) {
                pinsOpen = false;
                return true;
            }
            if (focused && cancelEdit()) {
                return true;
            }
            if (replyTo != null) {
                replyTo = null;
                return true;
            }
            if (msgAnchor != null) {
                clearMessageSelection();
                return true;
            }
            return false;
        }
        if (pinsOpen) {
            if (search != null && key == 259 && !search.isEmpty()) {
                search = search.substring(0, search.length() - (search.length() > 1 && Character.isLowSurrogate(search.charAt(search.length() - 1)) ? 2 : 1));
                pinScroll = 0;
            }
            return true;
        }
        if (control && key == 70) {
            openSearch();
            return true;
        }
        if (control && key == KEY_C && msgAnchor != null && !(focused && hasSelection())) {
            copy(selectedMessageText());
            return true;
        }
        if (!focused) {
            return false;
        }

        switch (key) {
            case KEY_SPACE: {
                return true;
            }
            case KEY_ENTER:
            case KEY_KP_ENTER: {
                if (shift) {
                    insert("\n");
                } else {
                    submit();
                }
                return true;
            }
            case KEY_BACKSPACE: {
                if (hasSelection()) {
                    deleteSelection();
                } else if (caret > 0) {
                    text.deleteCharAt(caret - 1);
                    caret--;
                    selAnchor = -1;
                }
                return true;
            }
            case KEY_DELETE: {
                if (hasSelection()) {
                    deleteSelection();
                } else if (caret < text.length()) {
                    text.deleteCharAt(caret);
                    selAnchor = -1;
                }
                return true;
            }
            case KEY_LEFT: {
                moveCaret(caret - 1, shift);
                return true;
            }
            case KEY_RIGHT: {
                moveCaret(caret + 1, shift);
                return true;
            }
            case KEY_HOME:
            case KEY_END: {
                List<int[]> ranges = wrap(text.toString(), inputTextWidth());
                int[] range = ranges.get(lineOfCaret(ranges));
                moveCaret(key == KEY_HOME ? range[0] : range[1], shift);
                return true;
            }
            case KEY_UP:
            case KEY_DOWN: {
                List<int[]> ranges = wrap(text.toString(), inputTextWidth());
                int line = lineOfCaret(ranges);
                int target = line + (key == KEY_UP ? -1 : 1);
                if (target >= 0 && target < ranges.size()) {
                    int offset = font.width(text.substring(ranges.get(line)[0], caret));
                    moveCaret(caretInRange(ranges.get(target), offset), shift);
                }
                return true;
            }
            case KEY_A: {
                if (control) {
                    selAnchor = 0;
                    caret = text.length();
                    return true;
                }
                return false;
            }
            case KEY_C: {
                if (control) {
                    if (hasSelection()) {
                        copy(text.substring(Math.min(selAnchor, caret), Math.max(selAnchor, caret)));
                    }
                    return true;
                }
                return false;
            }
            case KEY_X: {
                if (control) {
                    if (hasSelection()) {
                        copy(text.substring(Math.min(selAnchor, caret), Math.max(selAnchor, caret)));
                        deleteSelection();
                    }
                    return true;
                }
                return false;
            }
            case KEY_V: {
                if (control) {
                    String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
                    if (clipboard != null) {
                        StringBuilder clean = new StringBuilder();
                        for (char c : clipboard.replace("\r\n", "\n").replace('\r', '\n').toCharArray()) {
                            if (c == '\n' || (c >= 32 && c != 127)) {
                                clean.append(c);
                            }
                        }
                        insert(clean.toString());
                    }
                    return true;
                }
                return false;
            }
            default: {
                return false;
            }
        }
    }
}
