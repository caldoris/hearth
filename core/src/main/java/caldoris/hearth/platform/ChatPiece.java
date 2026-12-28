package caldoris.hearth.platform;

public final class ChatPiece {
    public final String text;
    public final String hover;
    public final String command;

    public ChatPiece(String text, String hover, String command) {
        this.text = text;
        this.hover = hover;
        this.command = command;
    }

    public static ChatPiece plain(String text) {
        return new ChatPiece(text, null, null);
    }
}
