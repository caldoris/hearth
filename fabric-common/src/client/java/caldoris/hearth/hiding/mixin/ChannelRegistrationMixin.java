package caldoris.hearth.hiding.mixin;

import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.protection.ClientSpoofer;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ChannelRegistrationMixin {
    @Inject(method = "handleConfigurationFinished", at = @At("HEAD"))
    private void onConfigurationFinished(ClientboundFinishConfigurationPacket packet, CallbackInfo ci) {
        HiderConfig config = HiderConfig.getInstance();

        if (!config.shouldSpoofChannels()) {
            return;
        }

        String brand = config.getEffectiveBrand();
        Hider.LOGGER.debug("[Hider] Configuration finished - advertising brand '{}'", brand);

        if (ClientSpoofer.isVanillaMode()) {
            Hider.LOGGER.debug("[Hider] VANILLA MODE - all custom payloads blocked");
        } else if (ClientSpoofer.isFabricMode()) {
            Hider.LOGGER.debug("[Hider] FABRIC MODE - non-whitelisted mod channels blocked");
        }
    }
}
