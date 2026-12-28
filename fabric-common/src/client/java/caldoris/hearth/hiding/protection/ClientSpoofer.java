package caldoris.hearth.hiding.protection;

import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.tracking.ModRegistry;
import net.minecraft.resources.Identifier;

public class ClientSpoofer {
    public static boolean isVanillaMode() {
        HiderConfig config = HiderConfig.getInstance();
        return config.shouldSpoofChannels() && config.getSettings().isVanillaMode();
    }

    public static boolean isFabricMode() {
        HiderConfig config = HiderConfig.getInstance();
        return config.shouldSpoofChannels() && config.getSettings().isFabricMode();
    }

    public static boolean shouldDropInboundChannel(Identifier channel) {
        if ("minecraft".equals(channel.getNamespace())) return false;
        if (isVanillaMode()) return true;
        return isFabricMode() && !ModRegistry.isWhitelistedChannel(channel);
    }
}
