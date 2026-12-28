package caldoris.hearth.hiding.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.config.SpoofSettings;
import caldoris.hearth.hiding.protection.HiderFromPacketAccess;
import caldoris.hearth.hiding.protection.TranslationProtectionHandler;
import caldoris.hearth.hiding.protection.TranslationProtectionHandler.InterceptionType;
import caldoris.hearth.hiding.tracking.ModRegistry;
import caldoris.hearth.hiding.util.KeybindDefaults;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.KeybindContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Supplier;

@Mixin(KeybindContents.class)
public class KeybindContentsMixin implements HiderFromPacketAccess {
    @Shadow @Final
    private String name;

    @Unique
    private boolean hider$fromPacket = false;

    @Unique
    private Object hider$cachedBlocked = null;

    @Unique
    private boolean hider$reported = false;

    @Override
    public void hider$setFromPacket() {
        this.hider$fromPacket = true;
    }

    @WrapOperation(
        method = "getNestedComponent",
        at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;")
    )
    private Object hider$interceptKeybind(Supplier<?> supplier, Operation<Object> original) {
        if (!this.hider$fromPacket || Minecraft.getInstance().hasSingleplayerServer()) {
            return original.call(supplier);
        }
        if (hider$cachedBlocked != null) {
            return hider$cachedBlocked;
        }

        TranslationProtectionHandler.notifyExploitDetected();

        HiderConfig config = HiderConfig.getInstance();
        SpoofSettings settings = config.getSettings();

        if (ModRegistry.isWhitelistedKeybind(name)) {
            if (HiderConfig.getInstance().isDebugAlerts() || HiderConfig.getInstance().isLogDetections()) {
                String displayValue = hider$readKeybindDisplay();
                TranslationProtectionHandler.sendDetailDebug(InterceptionType.KEYBIND, name, displayValue, displayValue);
                TranslationProtectionHandler.logDetection(InterceptionType.KEYBIND, name, displayValue, displayValue);
            }
            return original.call(supplier);
        }

        if (!config.isTranslationProtectionEnabled()) {
            Object originalResult = original.call(supplier);
            String originalValue = originalResult instanceof Component c ? c.getString()
                : originalResult != null ? originalResult.toString() : name;
            TranslationProtectionHandler.sendDetailDebug(InterceptionType.KEYBIND, name, originalValue, originalValue);
            TranslationProtectionHandler.logDetection(InterceptionType.KEYBIND, name, originalValue, originalValue);
            return originalResult;
        }

        if (KeybindDefaults.hasDefault(name)) {
            if (!settings.isFakeDefaultKeybinds()) {
                Object originalResult = original.call(supplier);
                String originalValue = originalResult instanceof Component c ? c.getString()
                    : originalResult != null ? originalResult.toString() : name;
                TranslationProtectionHandler.sendDetailDebug(InterceptionType.KEYBIND, name, originalValue, originalValue);
                TranslationProtectionHandler.logDetection(InterceptionType.KEYBIND, name, originalValue, originalValue);
                return originalResult;
            }
            String spoofedValue = KeybindDefaults.getDefault(name);
            hider$logBlocked(name, spoofedValue);
            Component literal = Component.literal(spoofedValue);
            hider$cachedBlocked = literal;
            return literal;
        }

        String realValue = hider$readKeybindDisplay();
        String packValue = ModRegistry.getServerPackTranslation(name);
        String spoofed = packValue != null ? packValue : name;
        hider$reportBlocked(name, realValue, spoofed);
        Component replacement = Component.translatable(name);
        if (replacement.getContents() instanceof HiderFromPacketAccess access) {
            access.hider$setFromPacket();
            access.hider$setSilent();
        }
        hider$cachedBlocked = replacement;
        return replacement;
    }

    @Unique
    private void hider$logBlocked(String keybindName, String spoofedValue) {
        hider$reportBlocked(keybindName, hider$readKeybindDisplay(), spoofedValue);
    }

    @Unique
    private void hider$reportBlocked(String keybindName, String realValue, String spoofedValue) {
        if (hider$reported) return;
        hider$reported = true;
        if (!realValue.equals(spoofedValue)) {
            TranslationProtectionHandler.sendDetail(InterceptionType.KEYBIND, keybindName, realValue, spoofedValue);
        } else {
            TranslationProtectionHandler.sendDetailDebug(InterceptionType.KEYBIND, keybindName, realValue, spoofedValue);
        }
        TranslationProtectionHandler.logDetection(InterceptionType.KEYBIND, keybindName, realValue, spoofedValue);
    }

    @Unique
    private String hider$readKeybindDisplay() {
        try {
            Component display = KeyMapping.createNameSupplier(name).get();
            if (display != null) {
                return display.getString();
            }
        } catch (Exception e) {
            Hider.LOGGER.debug("[Hider] Failed to read keybind '{}': {}", name, e.getMessage());
        }
        return name;
    }
}
