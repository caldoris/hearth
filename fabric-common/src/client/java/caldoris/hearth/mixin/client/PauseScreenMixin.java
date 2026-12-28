package caldoris.hearth.mixin.client;

import caldoris.hearth.client.screen.SocialScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public class PauseScreenMixin {
    private static final int BUTTON_WIDTH = 204;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 4;

    @Inject(method = "createPauseMenu", at = @At("TAIL"))
    private void hearth$addFriendsButton(CallbackInfo callbackInfo) {
        PauseScreen screen = (PauseScreen) (Object) this;
        int friendsY = -1;

        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.getMessage().getString().equals("Advancements")) {
                friendsY = widget.getY();
                break;
            }
        }

        if (friendsY < 0) {
            friendsY = screen.height / 2 - 64;
        }

        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.getY() >= friendsY) {
                widget.setY(widget.getY() + BUTTON_HEIGHT + BUTTON_GAP);
            }
        }

        Button friendsButton = Button.builder(Component.literal("Hearth"), button ->
                Minecraft.getInstance().setScreenAndShow(new SocialScreen(screen)))
                .bounds((screen.width - BUTTON_WIDTH) / 2, friendsY, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build();
        ((ScreenAccessor) (Object) screen).invokeAddRenderableWidget(friendsButton);
    }
}
