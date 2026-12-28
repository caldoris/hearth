package caldoris.hearth.compat;

public interface GuiEventListener {
    default boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { return false; }

    default boolean mouseReleased(MouseButtonEvent event) { return false; }

    default boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) { return false; }

    default boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) { return false; }

    default boolean keyPressed(KeyEvent event) { return false; }

    default boolean charTyped(CharacterEvent event) { return false; }

    default void setFocused(boolean focused) { }

    default boolean isFocused() { return false; }

    default boolean isMouseOver(double mouseX, double mouseY) { return false; }
}
