package caldoris.hearth.compat;

import java.util.ArrayList;
import java.util.List;

public final class PointerBuffer {
    private final List<String> items = new ArrayList<String>();

    public PointerBuffer put(String item) {
        items.add(item);
        return this;
    }

    public PointerBuffer flip() {
        return this;
    }

    List<String> items() {
        return items;
    }
}
