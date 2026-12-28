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
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

@Mixin(TranslatableContents.class)
public abstract class TranslatableContentsMixin implements HiderFromPacketAccess {
    @Shadow @Final private String key;
    @Shadow @Final private String fallback;

    @Unique
    private boolean hider$fromPacket = false;

    @Unique
    private boolean hider$reported = false;

    @Unique
    private boolean hider$silent = false;

    @Override
    public void hider$setFromPacket() {
        this.hider$fromPacket = true;
    }

    @Override
    public void hider$setSilent() {
        this.hider$silent = true;
    }

    @Unique
    private static final String HIDER_ALLOW_ORIGINAL = "\0__hider_allow__";

    @WrapOperation(
        method = "decompose",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;)Ljava/lang/String;")
    )
    private String hider$wrapGetOrDefault(Language instance, String id, Operation<String> original) {
        String result = hider$handleTranslationLookup(id, id);
        if (result == HIDER_ALLOW_ORIGINAL) {
            return original.call(instance, id);
        }
        return result;
    }

    @WrapOperation(
        method = "decompose",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;")
    )
    private String hider$wrapGetOrDefaultWithFallback(Language instance, String keyArg, String defaultValue, Operation<String> original) {
        String result = hider$handleTranslationLookup(keyArg, defaultValue);
        if (result == HIDER_ALLOW_ORIGINAL) {
            return original.call(instance, keyArg, defaultValue);
        }
        return result;
    }

    @Unique
    private String hider$handleTranslationLookup(String translationKey, String defaultValue) {
        if (!this.hider$fromPacket || Minecraft.getInstance().hasSingleplayerServer()) {
            return HIDER_ALLOW_ORIGINAL;
        }

        TranslationProtectionHandler.notifyExploitDetected();

        if (ModRegistry.isVanillaTranslationKey(translationKey)) {
            hider$reportPassthrough(translationKey, defaultValue);
            return HIDER_ALLOW_ORIGINAL;
        }

        HiderConfig config = HiderConfig.getInstance();
        SpoofSettings settings = config.getSettings();

        if (!config.isTranslationProtectionEnabled()) {
            String realValue = hider$getRealTranslation(translationKey, defaultValue);
            TranslationProtectionHandler.sendDetailDebug(InterceptionType.TRANSLATION, translationKey, realValue, realValue);
            TranslationProtectionHandler.logDetection(InterceptionType.TRANSLATION, translationKey, realValue, realValue);
            return HIDER_ALLOW_ORIGINAL;
        }

        if (settings.isVanillaMode()) {
            String blockedValue = hider$getBlockedValue(translationKey, defaultValue);
            hider$logBlocked(translationKey, blockedValue);
            return blockedValue;
        }

        if (settings.isFabricMode()) {
            if (ModRegistry.isWhitelistedTranslationKey(translationKey)) {
                hider$reportPassthrough(translationKey, defaultValue);
                return HIDER_ALLOW_ORIGINAL;
            }
            String blockedValue = hider$getBlockedValue(translationKey, defaultValue);
            hider$logBlocked(translationKey, blockedValue);
            return blockedValue;
        }

        if (ModRegistry.isWhitelistedTranslationKey(translationKey)) {
            hider$reportPassthrough(translationKey, defaultValue);
            return HIDER_ALLOW_ORIGINAL;
        }
        String blockedValue = hider$getBlockedValue(translationKey, defaultValue);
        hider$logBlocked(translationKey, blockedValue);
        return blockedValue;
    }

    @Unique
    private void hider$logBlocked(String translationKey, String defaultValue) {
        if (hider$silent || hider$reported) return;
        hider$reported = true;
        String originalValue = hider$getRealTranslation(translationKey, defaultValue);

        if (!originalValue.equals(defaultValue)) {
            TranslationProtectionHandler.sendDetail(InterceptionType.TRANSLATION, translationKey, originalValue, defaultValue);
        } else {
            TranslationProtectionHandler.sendDetailDebug(InterceptionType.TRANSLATION, translationKey, originalValue, defaultValue);
        }
        TranslationProtectionHandler.logDetection(InterceptionType.TRANSLATION, translationKey, originalValue, defaultValue);
    }

    @Unique
    private String hider$getBlockedValue(String translationKey, String defaultValue) {
        String packValue = ModRegistry.getServerPackTranslation(translationKey);
        return packValue != null ? packValue : defaultValue;
    }

    @Unique
    private void hider$reportPassthrough(String translationKey, String defaultValue) {
        if (!HiderConfig.getInstance().isDebugAlerts() && !HiderConfig.getInstance().isLogDetections()) return;
        String realValue = hider$getRealTranslation(translationKey, defaultValue);
        TranslationProtectionHandler.sendDetailDebug(InterceptionType.TRANSLATION, translationKey, realValue, realValue);
        TranslationProtectionHandler.logDetection(InterceptionType.TRANSLATION, translationKey, realValue, realValue);
    }

    @Unique
    private String hider$getRealTranslation(String translationKey, String defaultValue) {
        try {
            Language lang = Language.getInstance();
            if (lang instanceof ClientLanguageAccessor accessor) {
                Map<String, String> storage = accessor.hider$getStorage();
                String value = storage.get(translationKey);
                return value != null ? value : defaultValue;
            }
        } catch (Exception e) {
            Hider.LOGGER.debug("[Hider] Failed to get real translation for key '{}': {}",
                    translationKey, e.getMessage());
        }
        return defaultValue;
    }
}
