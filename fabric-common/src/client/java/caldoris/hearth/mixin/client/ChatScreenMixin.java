package caldoris.hearth.mixin.client;

import caldoris.hearth.client.ChatTabBar;
import caldoris.hearth.client.ChatTabClicks;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ChatScreen.class)
public class ChatScreenMixin {
    @SuppressWarnings("unchecked")
    @Inject(method = "init", at = @At("TAIL"))
    private void hearth$addChatButtons(CallbackInfo callbackInfo) {
        ChatScreen screen = (ChatScreen) (Object) this;
        ChatTabBar bar = new ChatTabBar(screen.width, screen.height);
        ((List<GuiEventListener>) (List<?>) screen.children()).add(new ChatTabClicks(bar, screen));
        ((ScreenAccessor) (Object) screen).invokeAddRenderableOnly((graphics, mouseX, mouseY, partialTick) -> {
            bar.render(graphics, mouseX, mouseY);
        });
    }
}
