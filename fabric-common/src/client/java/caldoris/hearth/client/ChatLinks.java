package caldoris.hearth.client;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.net.URI;

public final class ChatLinks {
    private ChatLinks() {
    }

    public static MutableComponent link(String displayText, String url) {
        return Component.literal(displayText)
                .withStyle(style -> style.withClickEvent(new ClickEvent.OpenUrl(URI.create(url))).withUnderlined(true));
    }
}
