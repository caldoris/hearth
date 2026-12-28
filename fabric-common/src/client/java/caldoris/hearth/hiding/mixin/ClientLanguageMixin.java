package caldoris.hearth.hiding.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.lang.HiderLang;
import caldoris.hearth.hiding.protection.PackStripHandler;
import caldoris.hearth.hiding.tracking.ModIdResolver;
import caldoris.hearth.hiding.tracking.ModRegistry;
import caldoris.hearth.hiding.util.KeybindDefaults;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

@Mixin(ClientLanguage.class)
public class ClientLanguageMixin {
    @Unique
    private static boolean hider$loggedOnce = false;
    
    @Inject(method = "loadFrom", at = @At("HEAD"))
    private static void hider$onLoadStart(ResourceManager resourceManager, List<String> filenames,
            boolean defaultRightToLeft, CallbackInfoReturnable<ClientLanguage> cir) {
        ModRegistry.beginTranslationRebuild();
        HiderLang.reload(filenames);
        Hider.LOGGER.debug("[Hider] ClientLanguageMixin: Starting language load");
        hider$loggedOnce = false;
    }

    @Inject(method = "loadFrom", at = @At("RETURN"))
    private static void hider$onLoadComplete(ResourceManager resourceManager, List<String> filenames,
            boolean defaultRightToLeft, CallbackInfoReturnable<ClientLanguage> cir) {
        ModRegistry.commitTranslationRebuild();
        KeybindDefaults.reset();
        if (!hider$loggedOnce) {
            hider$loggedOnce = true;
            Hider.LOGGER.info("[Hider] Translation key tracking: {} vanilla, {} server pack, {} total",
                ModRegistry.getVanillaKeyCount(),
                ModRegistry.getServerPackKeyCount(),
                ModRegistry.getTranslationKeyCount());
        }
    }
    
    @WrapOperation(
        method = "appendFrom",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/locale/Language;loadFromJson(Ljava/io/InputStream;Ljava/util/function/BiConsumer;)V"))
    private static void hider$trackTranslationKeys(
            InputStream stream, 
            BiConsumer<String, String> output, 
            Operation<Void> original,
            @Local Resource resource) {
        PackResources pack = resource.source();
        String packId = pack != null ? pack.packId() : null;
        String sourcePackId = resource.sourcePackId();
        
        if ("vanilla".equals(packId) || "vanilla".equals(sourcePackId)
            || pack instanceof VanillaPackResources
        ) {
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                ModRegistry.recordVanillaTranslationKey(key);
                output.accept(key, value);
            });
            return;
        }
        
        String modId = hider$getModIdFromPack(pack);

        if (modId != null) {
            Set<String> modKeys = new HashSet<>();
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                ModRegistry.recordTranslationKey(modId, key);
                modKeys.add(key);
                output.accept(key, value);
            });
            
            Hider.LOGGER.debug("[Hider] Tracked {} translation keys from mod '{}'", modKeys.size(), modId);
            return;
        }
        
        String serverPackId = pack.packId();
        if (hider$isServerPackId(serverPackId)) {
            Set<String> serverKeys = new HashSet<>();
            original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                ModRegistry.recordServerPackTranslation(key, value);
                serverKeys.add(key);
                output.accept(key, value);
            });

            if (!serverKeys.isEmpty()) {
                Hider.LOGGER.debug("[Hider] Whitelisted {} server pack translation keys", serverKeys.size());
            }
            return;
        }
        
        if (pack instanceof PathPackResources) {
            if (packId != null && !packId.isEmpty() && !packId.equals("vanilla")
                    && !packId.startsWith("file/") && !hider$isServerPackId(packId)) {
                String extractedModId = packId.replace("fabric/", "").replace("mod/", "");
                if (!extractedModId.isEmpty()) {
                    Set<String> modKeys = new HashSet<>();
                    final String finalModId = extractedModId;
                    original.call(stream, (BiConsumer<String, String>) (key, value) -> {
                        ModRegistry.recordTranslationKey(finalModId, key);
                        modKeys.add(key);
                        output.accept(key, value);
                    });
                    Hider.LOGGER.debug("[Hider] Tracked {} translation keys from pack '{}' (mod: {})", 
                        modKeys.size(), packId, extractedModId);
                    return;
                }
            }
            original.call(stream, output);
            return;
        }
        
        Hider.LOGGER.debug("[Hider] Unknown pack type: {} - passing through without tracking", 
            pack.getClass().getName());
        original.call(stream, output);
    }
    
    @Unique
    private static String hider$getModIdFromPack(PackResources pack) {
        if (pack == null) return null;

        try {
            var method = pack.getClass().getMethod("getFabricModMetadata");
            var metadata = method.invoke(pack);
            if (metadata != null) {
                var getIdMethod = metadata.getClass().getMethod("getId");
                String id = (String) getIdMethod.invoke(metadata);
                if (id != null) return id;
            }
        } catch (Exception e) {
        }

        try {
            var method = pack.getClass().getMethod("getModMetadata");
            var metadata = method.invoke(pack);
            if (metadata != null) {
                var getIdMethod = metadata.getClass().getMethod("getId");
                String id = (String) getIdMethod.invoke(metadata);
                if (id != null) return id;
            }
        } catch (Exception e) {
        }

        String packId = pack.packId();
        if (packId != null && !packId.isEmpty() && !packId.equals("vanilla")
                && !packId.startsWith("file/") && !hider$isServerPackId(packId)) {
            if (FabricLoader.getInstance().getModContainer(packId).isPresent()) {
                return packId;
            }
        }

        return ModIdResolver.getModIdFromClass(pack.getClass());
    }

    @Unique
    private static boolean hider$isServerPackId(String packId) {
        if (packId == null) return false;
        return PackStripHandler.LEGACY_SERVER_PACK_ID.equals(packId)
                || packId.startsWith(PackStripHandler.SERVER_PACK_PREFIX);
    }
}
