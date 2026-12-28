package caldoris.hearth.compat;

public final class KeyEvent {
    private final int key;
    private final int scancode;
    private final int modifiers;

    public KeyEvent(int key, int scancode, int modifiers) {
        this.key = key;
        this.scancode = scancode;
        this.modifiers = modifiers;
    }

    public int key() { return key; }

    public int scancode() { return scancode; }

    public int modifiers() { return modifiers; }

    public boolean hasShiftDown() { return (modifiers & 1) != 0; }

    public boolean hasControlDown() { return (modifiers & 2) != 0; }

    public boolean hasAltDown() { return (modifiers & 4) != 0; }
}
