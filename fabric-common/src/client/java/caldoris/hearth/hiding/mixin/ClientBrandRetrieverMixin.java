package caldoris.hearth.hiding.mixin;

import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.config.HiderConfig;
import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(ClientBrandRetriever.class)
public class ClientBrandRetrieverMixin {
    @Unique
    private static final AtomicBoolean hider$logged = new AtomicBoolean(false);
    
    @Inject(method = "getClientModName", at = @At("HEAD"), cancellable = true, remap = false)
    private static void onGetClientModName(CallbackInfoReturnable<String> cir) {
        HiderConfig config = HiderConfig.getInstance();
        
        if (config.shouldSpoofBrand()) {
            String spoofedBrand = config.getSettings().getEffectiveBrand();
            
            if (hider$logged.compareAndSet(false, true)) {
                Hider.LOGGER.debug("[Hider] ClientBrandRetriever active - spoofing brand as: {}", spoofedBrand);
            }
            
            cir.setReturnValue(spoofedBrand);
        }
    }
}
