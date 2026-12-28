package caldoris.hearth.hiding.mixin;

import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.tracking.ModRegistry;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.KnownPacksManager;
import net.minecraft.server.packs.repository.KnownPack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

@Mixin(KnownPacksManager.class)
public class KnownPacksManagerMixin {
    @ModifyReturnValue(method = "trySelectingPacks", at = @At("RETURN"))
    private List<KnownPack> hider$filterModdedPacks(List<KnownPack> original) {
        if (!ModRegistry.isKnownPacksHookPresent()) return original;
        if (!HiderConfig.getInstance().shouldSpoofKnownPacks()) return original;

        boolean vanillaMode = HiderConfig.getInstance().getSettings().isVanillaMode();

        List<KnownPack> filtered = new ArrayList<>(original.size());
        for (KnownPack pack : original) {
            if ("minecraft".equals(pack.namespace())) {
                filtered.add(pack);
                continue;
            }
            if (vanillaMode) continue;
            if (ModRegistry.isWhitelistedKnownPack(pack.namespace(), pack.id(), pack.version())) {
                filtered.add(pack);
            }
        }
        return filtered;
    }
}
