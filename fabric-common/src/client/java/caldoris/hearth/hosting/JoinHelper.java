package caldoris.hearth.hosting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

public final class JoinHelper {
    private JoinHelper() {
    }

    public static void joinAddress(Screen currentScreen, String address, String displayName, java.util.UUID hostUuid) {
        if (hostUuid != null) {
            JoinWatcher.begin(hostUuid, displayName);
        }
        Minecraft client = Minecraft.getInstance();
        ServerData serverData = new ServerData(displayName, address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(currentScreen, client, ServerAddress.parseString(address), serverData, false, null);
    }
}
