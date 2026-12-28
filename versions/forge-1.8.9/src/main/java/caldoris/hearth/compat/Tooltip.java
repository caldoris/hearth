package caldoris.hearth.compat;

public final class Tooltip {
    private final String text;

    private Tooltip(String text) {
        this.text = text;
    }

    public static Tooltip create(Component component) {
        return new Tooltip(component.getString());
    }

    public String text() {
        return text;
    }
}
