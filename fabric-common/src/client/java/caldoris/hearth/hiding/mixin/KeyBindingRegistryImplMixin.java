package caldoris.hearth.hiding.mixin;

import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.tracking.ModIdResolver;
import caldoris.hearth.hiding.tracking.ModRegistry;
import net.fabricmc.fabric.impl.client.keymapping.KeyMappingRegistryImpl;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = KeyMappingRegistryImpl.class, remap = false)
public class KeyBindingRegistryImplMixin {
    @Unique
    private static boolean hider$loggedOnce = false;
    
    @Inject(method = "registerKeyMapping", at = @At("RETURN"))
    private static void hider$onKeybindRegister(CallbackInfoReturnable<KeyMapping> cir) {
        KeyMapping keyBinding = cir.getReturnValue();
        if (keyBinding == null) return;
        
        String modId = ModIdResolver.getModIdFromStacktrace();
        
        if (modId != null) {
            ModRegistry.recordKeybind(modId, keyBinding.getName());
            
            if (!hider$loggedOnce) {
                hider$loggedOnce = true;
                Hider.LOGGER.debug("[Hider] Mod keybind tracking active");
            }
        } else {
            Hider.LOGGER.debug("[Hider] Could not determine mod for keybind: {}", keyBinding.getName());
        }
    }
}
