package caldoris.hearth.compat;

public final class CharacterEvent {
    private final int codepoint;

    public CharacterEvent(int codepoint) {
        this.codepoint = codepoint;
    }

    public int codepoint() { return codepoint; }
}
