package caldoris.hearth.hiding;

import net.minecraft.network.chat.Component;

public final class PrivacyLogger {
    private PrivacyLogger() {
    }

    public static void showToastRaw(Component message, Object icon) {
    }

    public static void sendKeybindDetail(String detail) {
        sendKeybindDetail(Component.literal(detail).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
    }

    public static void sendKeybindDetail(Component detail) {
        Hider.logInfoAsync("[Hearth] {}", detail.getString());
    }
}
