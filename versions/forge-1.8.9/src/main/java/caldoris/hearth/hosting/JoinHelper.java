package caldoris.hearth.hosting;

import caldoris.hearth.compat.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;

public final class JoinHelper {
    private JoinHelper() {
    }

    public static void joinAddress(Screen currentScreen, String address, String displayName, java.util.UUID hostUuid) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null) {
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
        }
        GuiScreen back = new GuiMainMenu();
        mc.displayGuiScreen(new GuiConnecting(back, mc, new ServerData(displayName, address, false)));
    }
}
