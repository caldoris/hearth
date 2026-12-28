package caldoris.hearth.mixin.client;

import caldoris.hearth.client.screen.SocialScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    private static final int BUTTON_WIDTH = 90;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MARGIN = 4;

    @Inject(method = "init", at = @At("TAIL"))
    private void hearth$addFriendsButton(CallbackInfo callbackInfo) {
        TitleScreen screen = (TitleScreen) (Object) this;

        Button friendsButton = Button.builder(Component.literal("Hearth"), button ->
                Minecraft.getInstance().setScreenAndShow(new SocialScreen(screen)))
                .bounds(MARGIN, screen.height - BUTTON_HEIGHT - MARGIN, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build();
        ((ScreenAccessor) (Object) screen).invokeAddRenderableWidget(friendsButton);
    }
}
