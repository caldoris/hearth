package caldoris.hearth.hosting;

import caldoris.hearth.social.SocialService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Locale;
import java.util.Objects;

public final class HostingWatcher {
    private static final int CHECK_EVERY_TICKS = 40;

    private enum Mode {NONE, REMOTE}

    private int tickCounter = 0;
    private Mode lastMode = Mode.NONE;
    private String lastRemoteAddress = null;

    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void onClientTick(Minecraft client) {
        if (++tickCounter < CHECK_EVERY_TICKS) {
            return;
        }
        tickCounter = 0;

        SocialService.get().setSinglePlayer(client.getSingleplayerServer() != null && client.level != null);

        Mode mode;
        String remoteAddress = null;
        remoteAddress = joinableRemoteAddress(client);
        mode = remoteAddress != null ? Mode.REMOTE : Mode.NONE;

        if (mode == lastMode && Objects.equals(remoteAddress, lastRemoteAddress)) {
            return;
        }

        switch (mode) {
            case REMOTE -> SocialService.get().setHosting(true, remoteAddress);
            case NONE -> SocialService.get().setHosting(false, null);
        }

        lastMode = mode;
        lastRemoteAddress = remoteAddress;
    }

    private String joinableRemoteAddress(Minecraft client) {
        try {
            if (client.getSingleplayerServer() != null || client.level == null) {
                return null;
            }
            ServerData server = client.getCurrentServer();
            if (server == null) {
                return null;
            }
            if (server.type() == ServerData.Type.REALM || server.type() == ServerData.Type.LAN) {
                return null;
            }
            String address = server.ip;
            if (address == null || address.isBlank() || isPrivateAddress(address)) {
                return null;
            }
            return address.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isPrivateAddress(String address) {
        String host = address.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            host = end > 0 ? host.substring(1, end) : host;
        } else if (host.indexOf(':') == host.lastIndexOf(':') && host.contains(":")) {
            host = host.substring(0, host.indexOf(':'));
        }
        if (host.equals("localhost") || host.equals("::1") || host.equals("0.0.0.0")
                || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")
                || host.startsWith("169.254.") || host.endsWith(".local")) {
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
