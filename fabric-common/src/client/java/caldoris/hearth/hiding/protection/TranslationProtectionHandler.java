package caldoris.hearth.hiding.protection;

import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.PrivacyLogger;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.detection.PacketContext;
import caldoris.hearth.hiding.lang.HiderLang;
import caldoris.hearth.hiding.lang.HiderStrings;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class TranslationProtectionHandler {
    public enum InterceptionType {
        TRANSLATION("Translation"),
        KEYBIND("Keybind");

        private final String displayName;

        InterceptionType(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    private record AlertDedupeKey(InterceptionType type, String keyName) {}

    private record LogDedupeKey(
        InterceptionType type,
        String packetName,
        String keyName,
        String originalValue,
        String spoofedValue
    ) {}

    private static final Set<AlertDedupeKey> alertedKeys =
        ConcurrentHashMap.newKeySet();
    private static final Set<LogDedupeKey> loggedKeys =
        ConcurrentHashMap.newKeySet();

    private static final int MAX_DEDUPE_ENTRIES = 500;

    private static final int MAX_ALERT_VALUE_LEN = 256;

    private static volatile long lastHeaderTime = 0;
    private static volatile boolean headerPending = false;

    private static final long HEADER_COOLDOWN_MS = 5000;

    private TranslationProtectionHandler() {}

    public static void notifyExploitDetected() {
        if (!shouldProcess()) {
            return;
        }

        long now = System.currentTimeMillis();

        if (now - lastHeaderTime < HEADER_COOLDOWN_MS) {
            return;
        }

        headerPending = true;
    }

    private static void emitHeader() {
        String source = PacketContext.getPacketName();
        caldoris.hearth.hiding.ProbeLog.record("key resolution probe (via " + source + ")");

        if (HiderConfig.getInstance().shouldShowAlerts()) {
            Hider.logInfoAsync("[Hearth] A server tried to detect your mods (key resolution probe via {}); it was answered as if they weren't there.", source);
        }

        if (HiderConfig.getInstance().shouldShowToasts()) {
            PrivacyLogger.showToastRaw(
                Component.literal(
                    HiderLang.tr(HiderStrings.TOAST_KEYRESOLUTION)
                ).withStyle(ChatFormatting.RED),
                null
            );
        }

        if (HiderConfig.getInstance().isLogDetections()) {
            Hider.logInfoAsync(
                "[Hider] Key resolution exploit detected via {}",
                source
            );
        }
    }

    public static void sendDetail(
        InterceptionType type,
        String keyName,
        String originalValue,
        String spoofedValue
    ) {
        if (!HiderConfig.getInstance().shouldShowAlerts()) {
            return;
        }

        if (alertedKeys.size() >= MAX_DEDUPE_ENTRIES) {
            alertedKeys.clear();
        }

        if (!alertedKeys.add(new AlertDedupeKey(type, keyName))) {
            return;
        }

        if (headerPending) {
            headerPending = false;
            lastHeaderTime = System.currentTimeMillis();
            emitHeader();
        }

        String detailText = "[" + truncateForAlert(keyName) + "] '"
            + truncateForAlert(originalValue) + "'→'"
            + truncateForAlert(spoofedValue) + "'";

        if (HiderConfig.getInstance().isDebugAlerts()) {
            String packetName = PacketContext.getPacketName();
            MutableComponent detail = Component.literal(
                "[" + type.getDisplayName() + ":" + packetName + "] "
            )
                .withStyle(ChatFormatting.DARK_PURPLE)
                .append(
                    Component.literal(detailText).withStyle(ChatFormatting.DARK_GRAY)
                );
            PrivacyLogger.sendKeybindDetail(detail);
        } else {
            PrivacyLogger.sendKeybindDetail(detailText);
        }
    }

    public static void sendDetailDebug(
        InterceptionType type,
        String keyName,
        String originalValue,
        String spoofedValue
    ) {
        if (!HiderConfig.getInstance().isDebugAlerts()) return;
        sendDetail(type, keyName, originalValue, spoofedValue);
    }

    public static void logDetection(
        InterceptionType type,
        String keyName,
        String originalValue,
        String spoofedValue
    ) {
        if (!HiderConfig.getInstance().isLogDetections()) {
            return;
        }

        String packetName = PacketContext.getPacketName();

        if (loggedKeys.size() >= MAX_DEDUPE_ENTRIES) {
            loggedKeys.clear();
        }

        if (
            !loggedKeys.add(
                new LogDedupeKey(
                    type,
                    packetName,
                    keyName,
                    originalValue,
                    spoofedValue
                )
            )
        ) {
            return;
        }

        Hider.logInfoAsync(
            "[{}:{}] '{}' '{}' -> '{}'",
            type.getDisplayName(),
            packetName,
            keyName,
            originalValue,
            spoofedValue
        );
    }

    private static String truncateForAlert(String value) {
        if (value == null || value.length() <= MAX_ALERT_VALUE_LEN) {
            return value;
        }
        return value.substring(0, MAX_ALERT_VALUE_LEN) + "…(" + value.length() + " chars)";
    }

    private static boolean shouldProcess() {
        return (
            HiderConfig.getInstance().shouldShowAlerts() ||
            HiderConfig.getInstance().isLogDetections()
        );
    }

    public static void clearDedup() {
        alertedKeys.clear();
        loggedKeys.clear();
        headerPending = false;
    }
}
