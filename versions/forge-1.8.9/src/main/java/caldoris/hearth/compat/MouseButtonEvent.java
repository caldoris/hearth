package caldoris.hearth.compat;

public final class MouseButtonEvent {
    private final double x;
    private final double y;
    private final int button;
    private final int modifiers;

    public MouseButtonEvent(double x, double y, int button, int modifiers) {
        this.x = x;
        this.y = y;
        this.button = button;
        this.modifiers = modifiers;
    }

    public double x() { return x; }

    public double y() { return y; }

    public int button() { return button; }

    public int modifiers() { return modifiers; }

    public boolean hasShiftDown() { return (modifiers & 1) != 0; }

    public boolean hasControlDown() { return (modifiers & 2) != 0; }

    public boolean hasAltDown() { return (modifiers & 4) != 0; }
}
