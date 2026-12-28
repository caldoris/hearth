package caldoris.hearth.compat;

public final class MemoryStack implements AutoCloseable {
    private MemoryStack() {
    }

    public static MemoryStack stackPush() {
        return new MemoryStack();
    }

    public PointerBuffer mallocPointer(int size) {
        return new PointerBuffer();
    }

    public String UTF8(String text) {
        return text;
    }

    @Override
    public void close() {
    }
}
