package caldoris.hearth.compat;

import net.minecraft.client.gui.GuiScreen;

import java.util.function.Consumer;
import java.util.function.Predicate;

public class EditBox extends AbstractWidget {
    private final Font font;
    private String value = "";
    private int maxLength = 32;
    private Component hint;
    private Consumer<String> responder;
    private Predicate<String> filter = new Predicate<String>() {
        @Override
        public boolean test(String s) {
            return true;
        }
    };
    private int cursor;
    private int anchor;
    private int displayPos;
    private boolean editable = true;
    private boolean bordered = true;
    private long focusedAt;

    public EditBox(Font font, int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
        this.font = font;
    }

    public String getValue() { return value; }

    public void setValue(String text) {
        if (!filter.test(text)) {
            return;
        }
        value = text.length() > maxLength ? text.substring(0, maxLength) : text;
        cursor = anchor = value.length();
        displayPos = 0;
        changed();
    }

    public void setMaxLength(int maxLength) {
        this.maxLength = maxLength;
        if (value.length() > maxLength) {
            value = value.substring(0, maxLength);
            cursor = Math.min(cursor, maxLength);
            anchor = Math.min(anchor, maxLength);
            changed();
        }
    }

    public void setHint(Component hint) { this.hint = hint; }

    public void setResponder(Consumer<String> responder) { this.responder = responder; }

    public void setFilter(Predicate<String> filter) { this.filter = filter; }

    public void setEditable(boolean editable) { this.editable = editable; }

    public void setBordered(boolean bordered) { this.bordered = bordered; }

    public int getCursorPosition() { return cursor; }

    public String getHighlighted() {
        int a = Math.min(cursor, anchor);
        int b = Math.max(cursor, anchor);
        return value.substring(a, b);
    }

    private void changed() {
        if (responder != null) {
            responder.accept(value);
        }
    }

    public void insertText(String text) {
        if (!editable) {
            return;
        }
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 32 && c != 127) {
                clean.append(c);
            }
        }
        int a = Math.min(cursor, anchor);
        int b = Math.max(cursor, anchor);
        int room = maxLength - (value.length() - (b - a));
        if (room <= 0) {
            return;
        }
        String insert = clean.length() > room ? clean.substring(0, room) : clean.toString();
        String next = value.substring(0, a) + insert + value.substring(b);
        if (!filter.test(next)) {
            return;
        }
        value = next;
        cursor = anchor = a + insert.length();
        changed();
    }

    private void deleteRange(int from, int to) {
        if (!editable) {
            return;
        }
        int a = Math.min(from, to);
        int b = Math.max(from, to);
        if (a == b) {
            return;
        }
        String next = value.substring(0, a) + value.substring(b);
        if (!filter.test(next)) {
            return;
        }
        value = next;
        cursor = anchor = a;
        changed();
    }

    private boolean hasSelection() { return cursor != anchor; }

    private int wordLeft(int from) {
        int i = from;
        while (i > 0 && value.charAt(i - 1) == ' ') {
            i--;
        }
        while (i > 0 && value.charAt(i - 1) != ' ') {
            i--;
        }
        return i;
    }

    private int wordRight(int from) {
        int i = from;
        while (i < value.length() && value.charAt(i) != ' ') {
            i++;
        }
        while (i < value.length() && value.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private void moveTo(int pos, boolean extendSelection) {
        cursor = Math.max(0, Math.min(value.length(), pos));
        if (!extendSelection) {
            anchor = cursor;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!isFocused() || !visible) {
            return false;
        }
        int key = event.key();
        boolean ctrl = event.hasControlDown();
        boolean shift = event.hasShiftDown();
        if (ctrl && key == 65) {
            anchor = 0;
            cursor = value.length();
            return true;
        }
        if (ctrl && key == 67) {
            GuiScreen.setClipboardString(getHighlighted());
            return true;
        }
        if (ctrl && key == 88) {
            if (hasSelection()) {
                GuiScreen.setClipboardString(getHighlighted());
                deleteRange(cursor, anchor);
            }
            return true;
        }
        if (ctrl && key == 86) {
            String clip = GuiScreen.getClipboardString();
            if (clip != null) {
                insertText(clip);
            }
            return true;
        }
        switch (key) {
            case 263:
                moveTo(hasSelection() && !shift ? Math.min(cursor, anchor) : (ctrl ? wordLeft(cursor) : cursor - 1), shift);
                return true;
            case 262:
                moveTo(hasSelection() && !shift ? Math.max(cursor, anchor) : (ctrl ? wordRight(cursor) : cursor + 1), shift);
                return true;
            case 268:
                moveTo(0, shift);
                return true;
            case 269:
                moveTo(value.length(), shift);
                return true;
            case 259:
                if (hasSelection()) {
                    deleteRange(cursor, anchor);
                } else if (cursor > 0) {
                    deleteRange(ctrl ? wordLeft(cursor) : cursor - 1, cursor);
                }
                return true;
            case 261:
                if (hasSelection()) {
                    deleteRange(cursor, anchor);
                } else if (cursor < value.length()) {
                    deleteRange(cursor, ctrl ? wordRight(cursor) : cursor + 1);
                }
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!isFocused() || !visible || !editable) {
            return false;
        }
        int cp = event.codepoint();
        if (cp < 32 || cp == 127) {
            return false;
        }
        insertText(new String(Character.toChars(cp)));
        return true;
    }

    private int indexAt(double mouseX) {
        int inner = getX() + (bordered ? 4 : 0);
        String visible = value.substring(displayPos);
        int pos = 0;
        int width = 0;
        while (pos < visible.length()) {
            int w = font.width(String.valueOf(visible.charAt(pos)));
            if (inner + width + w / 2 > mouseX) {
                break;
            }
            width += w;
            pos++;
        }
        return displayPos + pos;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!visible || event.button() != 0) {
            return false;
        }
        if (!isMouseOver(event.x(), event.y())) {
            return false;
        }
        setFocused(true);
        if (doubleClick) {
            anchor = wordLeft(cursor);
            cursor = wordRight(cursor);
            if (cursor > anchor && cursor <= value.length() && cursor > 0 && value.charAt(cursor - 1) == ' ') {
                cursor--;
            }
        } else {
            moveTo(indexAt(event.x()), event.hasShiftDown());
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (isFocused() && event.button() == 0) {
            moveTo(indexAt(event.x()), true);
            return true;
        }
        return false;
    }

    @Override
    public void setFocused(boolean focused) {
        if (focused && !isFocused()) {
            focusedAt = System.currentTimeMillis();
        }
        super.setFocused(focused);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        if (bordered) {
            g.fill(x, y, x + width, y + height, isFocused() ? 0xFFFFFFFF : 0xFFA0A0A0);
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF000000);
        }
        int innerX = x + (bordered ? 4 : 0);
        int innerW = width - (bordered ? 8 : 0);
        int textY = bordered ? y + (height - 8) / 2 : y;
        int color = editable ? 0xFFE0E0E0 : 0xFF707070;

        if (cursor < displayPos) {
            displayPos = cursor;
        }
        while (displayPos < cursor && font.width(value.substring(displayPos, cursor)) > innerW - 2) {
            displayPos++;
        }
        displayPos = Math.min(displayPos, value.length());

        String shown = font.plainSubstrByWidth(value.substring(displayPos), innerW);
        if (value.isEmpty() && !isFocused() && hint != null) {
            g.text(font, hint.getString(), innerX, textY, 0xFF808080, true);
            return;
        }
        if (hasSelection() && isFocused()) {
            int a = Math.max(Math.min(cursor, anchor), displayPos) - displayPos;
            int b = Math.min(Math.max(cursor, anchor) - displayPos, shown.length());
            if (b > a) {
                int sx = innerX + font.width(shown.substring(0, a));
                int ex = innerX + font.width(shown.substring(0, b));
                g.fill(sx, textY - 1, ex, textY + 9, 0xAA3A78D6);
            }
        }
        g.text(font, shown, innerX, textY, color, true);
        if (isFocused() && ((System.currentTimeMillis() - focusedAt) / 300L) % 2L == 0L) {
            int rel = Math.max(0, Math.min(cursor - displayPos, shown.length()));
            int cx = innerX + font.width(shown.substring(0, rel));
            if (cursor >= value.length()) {
                g.text(font, "_", cx, textY, color, true);
            } else {
                g.fill(cx, textY - 1, cx + 1, textY + 9, 0xFFD0D0D0);
            }
        }
    }
}
