package caldoris.hearth.hosting;

import caldoris.hearth.social.SocialService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

import java.util.UUID;

public final class JoinWatcher {
    private static volatile UUID pendingHost;
    private static volatile String pendingName;
    private static volatile long startedAt;

    private JoinWatcher() {
    }

    public static void begin(UUID hostUuid, String hostName) {
        pendingHost = hostUuid;
        pendingName = hostName;
        startedAt = System.currentTimeMillis();
    }

    public static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> pendingHost = null);
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            UUID host = pendingHost;
            if (host == null) {
                return;
            }
            if (System.currentTimeMillis() - startedAt > 120_000) {
                pendingHost = null;
                return;
            }
            if ("DisconnectedScreen".equals(screen.getClass().getSimpleName())) {
                String name = pendingName;
                pendingHost = null;
                SocialService.get().onJoinFailed(host, name);
            }
        });
    }
}
