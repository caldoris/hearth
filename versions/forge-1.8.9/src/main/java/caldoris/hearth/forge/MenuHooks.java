package caldoris.hearth.forge;

import caldoris.hearth.client.ChatTabBar;
import caldoris.hearth.client.screen.SkinEditorScreen;
import caldoris.hearth.client.screen.SocialScreen;
import caldoris.hearth.compat.GuiGraphicsExtractor;
import caldoris.hearth.compat.RealScreen;
import caldoris.hearth.social.SocialService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class MenuHooks {
    private static final int BUTTON_ID = 7007;
    private static final KeyBinding OPEN = new KeyBinding("Open Hearth", Keyboard.KEY_K, "Hearth");
    private static volatile boolean openRequested;
    private static volatile String openKind;
    private static volatile String openArg;

    private int savedFramerateLimit = -1;

    private final ForgeHosting hosting = new ForgeHosting();

    private ChatTabBar chatBar;

    public static void registerKey() {
        ClientRegistry.registerKeyBinding(OPEN);
    }

    public static void requestOpen(String kind, String arg) {
        openKind = kind;
        openArg = arg;
        openRequested = true;
    }

    private static boolean isMenu(GuiScreen gui) {
        return gui instanceof GuiIngameMenu || gui instanceof GuiMainMenu;
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        liftFramerateLimitInSkinEditor(mc);
        caldoris.hearth.client.GuiCursor.tick();
        hosting.tick(mc);
        caldoris.hearth.client.ScreenshotWatcher.tick();
        caldoris.hearth.client.CapeHook.tick();
        if (OPEN.isPressed() && mc.currentScreen == null) {
            openRequested = true;
        }
        if (openRequested && (mc.currentScreen == null || mc.currentScreen instanceof GuiChat)) {
            openRequested = false;
            if ("screenshot".equals(openKind)) {
                caldoris.hearth.client.screen.ScreenshotEditorScreen.openFromChat(openArg);
            } else {
                mc.displayGuiScreen(openKind == null ? new SocialScreen(null) : new SocialScreen(null, openKind, openArg));
            }
            openKind = null;
            openArg = null;
        }
    }

    private void liftFramerateLimitInSkinEditor(Minecraft mc) {
        boolean editorOpen = mc.currentScreen instanceof SkinEditorScreen;
        if (editorOpen && savedFramerateLimit < 0) {
            savedFramerateLimit = mc.gameSettings.limitFramerate;
            mc.gameSettings.limitFramerate = 260;
        } else if (!editorOpen && savedFramerateLimit >= 0) {
            mc.gameSettings.limitFramerate = savedFramerateLimit;
            savedFramerateLimit = -1;
        }
    }

    @SubscribeEvent
    public void onInit(GuiScreenEvent.InitGuiEvent.Post event) {
        if (event.gui instanceof GuiChat) {
            chatBar = new ChatTabBar(event.gui.width, event.gui.height);
            return;
        }
        chatBar = null;
        if (!isMenu(event.gui)) {
            return;
        }
        int unread = 0;
        try {
            unread = SocialService.get().totalUnreadCount();
        } catch (RuntimeException ignored) {
        }
        event.buttonList.add(new GuiButton(BUTTON_ID, 4, 4, 76, 20, unread > 0 ? "Hearth (" + unread + ")" : "Hearth"));
    }

    @SubscribeEvent
    public void onDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (chatBar != null && event.gui instanceof GuiChat) {
            chatBar.render(GuiGraphicsExtractor.INSTANCE, event.mouseX, event.mouseY);
        }
    }

    @SubscribeEvent
    public void onMouse(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (chatBar == null || !(event.gui instanceof GuiChat) || !Mouse.getEventButtonState() || Mouse.getEventButton() != 0) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        int x = Mouse.getEventX() * event.gui.width / mc.displayWidth;
        int y = event.gui.height - Mouse.getEventY() * event.gui.height / mc.displayHeight - 1;
        int index = chatBar.indexAt(x, y);
        if (index >= 0) {
            chatBar.activate(index, new RealScreen(chatToReturnTo(event.gui)));
            event.setCanceled(true);
        }
    }

    private static GuiScreen chatToReturnTo(GuiScreen chat) {
        try {
            GuiTextField field = ReflectionHelper.getPrivateValue(GuiChat.class, (GuiChat) chat, "inputField", "field_146415_a");
            return new GuiChat(field.getText());
        } catch (RuntimeException ignored) {
            return chat;
        }
    }

    @SubscribeEvent
    public void onAction(GuiScreenEvent.ActionPerformedEvent.Post event) {
        if (event.button.id == BUTTON_ID && isMenu(event.gui)) {
            Minecraft.getMinecraft().displayGuiScreen(new SocialScreen(new RealScreen(event.gui)));
        }
    }
}
