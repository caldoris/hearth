package caldoris.hearth.compat;

public class Component {
    private final String text;

    protected Component(String text) {
        this.text = text == null ? "" : text;
    }

    public static MutableComponent literal(String text) {
        return new MutableComponent(text);
    }

    public static Component empty() {
        return new MutableComponent("");
    }

    public String getString() {
        return text;
    }

    @Override
    public String toString() {
        return text;
    }
}
