package caldoris.hearth.forge;

import caldoris.hearth.social.SocialService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Locale;

final class ForgeHosting {
    private static final int CHECK_EVERY_TICKS = 40;

    private int tickCounter;
    private boolean lastKnown;
    private String lastAddress;

    void tick(Minecraft mc) {
        if (++tickCounter < CHECK_EVERY_TICKS) {
            return;
        }
        tickCounter = 0;
        try {
            boolean inWorld = mc.theWorld != null;
            SocialService service = SocialService.get();
            service.setSinglePlayer(inWorld && mc.isSingleplayer());
            String address = inWorld && !mc.isSingleplayer() ? joinableAddress(mc) : null;
            if (!lastKnown || (address == null ? lastAddress != null : !address.equals(lastAddress))) {
                service.setHosting(address != null, address);
                lastKnown = true;
                lastAddress = address;
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static String joinableAddress(Minecraft mc) {
        ServerData server = mc.getCurrentServerData();
        if (server == null || server.serverIP == null) {
            return null;
        }
        String address = server.serverIP.trim();
        if (address.isEmpty() || isPrivate(address)) {
            return null;
        }
        return address;
    }

    private static boolean isPrivate(String address) {
        String host = address.toLowerCase(Locale.ROOT);
        int colon = host.lastIndexOf(':');
        if (colon > 0 && host.indexOf(':') == colon) {
            host = host.substring(0, colon);
        }
        if (host.equals("localhost") || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")
                || host.startsWith("169.254.") || host.equals("0.0.0.0") || host.equals("::1") || host.endsWith(".local")) {
            return true;
        }
        if (host.startsWith("172.")) {
            String[] parts = host.split("\\.");
            if (parts.length > 1) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }
}
