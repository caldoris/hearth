package caldoris.hearth.compat;

public abstract class AbstractWidget implements Renderable, GuiEventListener {
    private int x;
    private int y;
    protected int width;
    protected int height;
    private Component message;
    public boolean active = true;
    public boolean visible = true;
    private boolean focused;
    private Tooltip tooltip;

    protected AbstractWidget(int x, int y, int width, int height, Component message) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.message = message == null ? Component.empty() : message;
    }

    public int getX() { return x; }

    public int getY() { return y; }

    public void setX(int x) { this.x = x; }

    public void setY(int y) { this.y = y; }

    public int getWidth() { return width; }

    public int getHeight() { return height; }

    public void setWidth(int width) { this.width = width; }

    public void setHeight(int height) { this.height = height; }

    public Component getMessage() { return message; }

    public void setMessage(Component message) { this.message = message; }

    public void setTooltip(Tooltip tooltip) { this.tooltip = tooltip; }

    public Tooltip getTooltip() { return tooltip; }

    @Override
    public boolean isFocused() { return focused; }

    @Override
    public void setFocused(boolean focused) { this.focused = focused; }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return visible && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (!visible) {
            return;
        }
        extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
        if (tooltip != null && isMouseOver(mouseX, mouseY)) {
            Screen.queueTooltip(tooltip.text(), mouseX, mouseY);
        }
    }

    protected abstract void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick);
}
