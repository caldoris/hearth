package caldoris.hearth.hiding.config;

import java.util.HashSet;
import java.util.Set;

public final class HiderConfig {
    private static final HiderConfig INSTANCE = new HiderConfig();

    private final SpoofSettings settings = new SpoofSettings();
    private volatile boolean active;
    private volatile Set<String> forcedHidden = new HashSet<>();
    private volatile String currentServer;

    private HiderConfig() {
        settings.setAlertHintShown(true);
    }

    public static HiderConfig getInstance() {
        return INSTANCE;
    }

    public SpoofSettings getSettings() {
        return settings;
    }

    public synchronized void configure(boolean hide, Set<String> visibleModIds, Set<String> hiddenModIds) {
        configure(hide, visibleModIds, hiddenModIds, false);
    }

    public synchronized void configure(boolean hide, Set<String> visibleModIds, Set<String> hiddenModIds, boolean vanilla) {
        boolean vanillaNow = hide && vanilla;
        active = hide;
        forcedHidden = hide ? new HashSet<>(hiddenModIds) : new HashSet<>();
        settings.setSpoofAsVanilla(vanillaNow);
        settings.setWhitelistMode(!hide ? SpoofSettings.WhitelistMode.AUTO
                : vanillaNow ? SpoofSettings.WhitelistMode.OFF : SpoofSettings.WhitelistMode.CUSTOM);
        settings.setWhitelistedMods(hide && !vanillaNow ? new HashSet<>(visibleModIds) : new HashSet<>());
        caldoris.hearth.hiding.tracking.ModRegistry.rebuildDependencyClosure();
    }

    public boolean isForcedHidden(String modId) {
        return active && modId != null && forcedHidden.contains(modId);
    }

    public boolean isActive() {
        return active;
    }

    public void setCurrentServer(String server) {
        this.currentServer = server;
    }

    public String getCurrentServer() {
        return currentServer;
    }

    public void save() {
    }

    public boolean shouldSpoofBrand() {
        return active && settings.isVanillaMode();
    }

    public boolean shouldSpoofChannels() {
        return active;
    }

    public boolean shouldSpoofKnownPacks() {
        return active;
    }

    public String getEffectiveBrand() {
        return settings.getEffectiveBrand();
    }

    public boolean isTranslationProtectionEnabled() {
        return active && settings.isTranslationProtectionEnabled();
    }

    public boolean isMeteorFix() {
        return false;
    }

    public boolean shouldShowAlerts() {
        return active;
    }

    public boolean shouldShowToasts() {
        return false;
    }

    public boolean isLogDetections() {
        return false;
    }

    public boolean isDebugAlerts() {
        return false;
    }
}
