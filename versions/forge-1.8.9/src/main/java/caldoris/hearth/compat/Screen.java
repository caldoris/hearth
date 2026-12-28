package caldoris.hearth.compat;

import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public abstract class Screen extends GuiScreen {
    protected final Component title;
    protected Font font = Font.INSTANCE;
    protected Minecraft minecraft = Minecraft.getInstance();

    private final List<Renderable> renderables = new ArrayList<Renderable>();
    private final List<GuiEventListener> children = new ArrayList<GuiEventListener>();
    private GuiEventListener focused;
    private int lastDragX;
    private int lastDragY;
    private long lastClickAt;
    private int lastClickButton = -1;
    private int lastClickX;
    private int lastClickY;

    private static String tooltipText;
    private static int tooltipX;
    private static int tooltipY;

    protected Screen(Component title) {
        this.title = title;
    }

    protected void init() {
    }

    public void tick() {
    }

    public void removed() {
    }

    public void onClose() {
        minecraft.setScreen(null);
    }

    public void onFilesDrop(java.util.List<java.nio.file.Path> paths) {
    }

    public boolean shouldCloseOnEsc() {
        return true;
    }

    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        for (Renderable renderable : new ArrayList<Renderable>(renderables)) {
            renderable.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (GuiEventListener child : new ArrayList<GuiEventListener>(children)) {
            if (child.mouseClicked(event, doubleClick)) {
                setFocused(child);
                return true;
            }
        }
        setFocused(null);
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        for (GuiEventListener child : new ArrayList<GuiEventListener>(children)) {
            if (child.mouseReleased(event)) {
                return true;
            }
        }
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        for (GuiEventListener child : new ArrayList<GuiEventListener>(children)) {
            if (child.mouseDragged(event, dragX, dragY)) {
                return true;
            }
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        for (GuiEventListener child : new ArrayList<GuiEventListener>(children)) {
            if (child.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)) {
                return true;
            }
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (focused != null && focused.keyPressed(event)) {
            return true;
        }
        if (event.key() == 256 && shouldCloseOnEsc()) {
            onClose();
            return true;
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        return focused != null && focused.charTyped(event);
    }

    protected <T extends GuiEventListener & Renderable> T addRenderableWidget(T widget) {
        renderables.add(widget);
        children.add(widget);
        return widget;
    }

    protected <T extends Renderable> T addRenderableOnly(T renderable) {
        renderables.add(renderable);
        return renderable;
    }

    protected <T extends GuiEventListener> T addWidget(T listener) {
        children.add(listener);
        return listener;
    }

    protected void removeWidget(Object widget) {
        renderables.remove(widget);
        children.remove(widget);
        if (focused == widget) {
            focused = null;
        }
    }

    protected void clearWidgets() {
        renderables.clear();
        children.clear();
        focused = null;
    }

    protected void rebuildWidgets() {
        clearWidgets();
        init();
    }

    public List<GuiEventListener> children() {
        return children;
    }

    public GuiEventListener getFocused() {
        return focused;
    }

    public void setFocused(GuiEventListener listener) {
        if (focused == listener) {
            return;
        }
        if (focused != null) {
            focused.setFocused(false);
        }
        focused = listener;
        if (listener != null) {
            listener.setFocused(true);
        }
    }

    static void queueTooltip(String text, int x, int y) {
        tooltipText = text;
        tooltipX = x;
        tooltipY = y;
    }

    @Override
    public final void initGui() {
        font = Font.INSTANCE;
        minecraft = Minecraft.getInstance();
        Keyboard.enableRepeatEvents(true);
        clearWidgets();
        init();
    }

    @Override
    public final void updateScreen() {
        tick();
    }

    @Override
    public final void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        removed();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public final void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        tooltipText = null;
        extractRenderState(GuiGraphicsExtractor.INSTANCE, mouseX, mouseY, partialTicks);
        if (tooltipText != null) {
            int w = font.width(tooltipText) + 8;
            int x = Math.min(tooltipX + 10, width - w - 2);
            int y = Math.max(2, tooltipY - 14);
            GuiGraphicsExtractor g = GuiGraphicsExtractor.INSTANCE;
            g.fill(x - 1, y - 1, x + w + 1, y + 13, 0xFF3A2A5E);
            g.fill(x, y, x + w, y + 12, 0xF0100010);
            g.text(font, tooltipText, x + 4, y + 2, 0xFFFFFFFF, true);
        }
    }

    private static int modifiers() {
        return (isShiftKeyDown() ? 1 : 0) | (isCtrlKeyDown() ? 2 : 0) | (isAltKeyDown() ? 4 : 0);
    }

    @Override
    protected final void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        long now = System.currentTimeMillis();
        boolean doubleClick = mouseButton == lastClickButton && now - lastClickAt < 300L
                && Math.abs(mouseX - lastClickX) < 4 && Math.abs(mouseY - lastClickY) < 4;
        lastClickAt = doubleClick ? 0L : now;
        lastClickButton = mouseButton;
        lastClickX = mouseX;
        lastClickY = mouseY;
        lastDragX = mouseX;
        lastDragY = mouseY;
        mouseClicked(new MouseButtonEvent(mouseX, mouseY, mouseButton, modifiers()), doubleClick);
    }

    @Override
    protected final void mouseReleased(int mouseX, int mouseY, int state) {
        mouseReleased(new MouseButtonEvent(mouseX, mouseY, state, modifiers()));
    }

    @Override
    protected final void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        double dx = mouseX - lastDragX;
        double dy = mouseY - lastDragY;
        lastDragX = mouseX;
        lastDragY = mouseY;
        mouseDragged(new MouseButtonEvent(mouseX, mouseY, clickedMouseButton, modifiers()), dx, dy);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int x = Mouse.getEventX() * width / mc.displayWidth;
            int y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            mouseScrolled(x, y, 0.0, wheel > 0 ? 1.0 : -1.0);
        }
    }

    @Override
    protected final void keyTyped(char typedChar, int keyCode) throws IOException {
        int glfw = Keys.toGlfw(keyCode);
        boolean handled = keyPressed(new KeyEvent(glfw, keyCode, modifiers()));
        if (typedChar >= 32 && typedChar != 127 && !isCtrlKeyDown()) {
            charTyped(new CharacterEvent(typedChar));
        }
    }
}
