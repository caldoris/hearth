package caldoris.hearth.mixin.optional;

import caldoris.hearth.client.screen.SkinEditorScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.FramerateLimitTracker")
public class FramerateLimitTrackerMixin {
    private static final int UNLIMITED = 260;

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true, require = 0)
    private void hearth$unlimitedInSkinEditor(CallbackInfoReturnable<Integer> callbackInfo) {
        if (SkinEditorScreen.isShowing() && callbackInfo.getReturnValue() >= 60) {
            callbackInfo.setReturnValue(UNLIMITED);
        }
    }
}
