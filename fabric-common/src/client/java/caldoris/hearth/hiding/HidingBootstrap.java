package caldoris.hearth.hiding;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import caldoris.hearth.client.ToastNotifier;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.tracking.ModRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.Supplier;

public final class HidingBootstrap {
    private static final HidingBootstrap INSTANCE = new HidingBootstrap();

    private HidingBootstrap() {
    }

    public static void init() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            ModRegistry.scanInstalledModNamespaces();
            ModRegistry.inferJijNamespaceAliases();
            INSTANCE.scanRegisteredChannels();
            INSTANCE.scanModsForLanguageFiles();
            ModRegistry.indexKnownPackOwners();
            ModRegistry.rebuildDependencyClosure();
            caldoris.hearth.modtools.ModHider.get().applyHiding();
            if (HiderConfig.getInstance().isActive() && !HookCheck.healthy()) {
                ToastNotifier.tryShow("Mod Hider may not work", "This game version changed. Your hidden mods might be visible. Update Hearth.");
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ProbeLog.newConnection());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (HiderConfig.getInstance().isActive() && !HookCheck.healthy()) {
                ToastNotifier.tryShow("Mod Hider may not work", "Your hidden mods might be visible to this server.");
                client.execute(() -> {
                    if (client.player != null) {
                        client.player.sendSystemMessage(Component.literal("\u00a73[Hearth]\u00a7r \u00a7cMod Hider may not be working: your hidden mods might be visible. Update Hearth."));
                    }
                });
            }
        });
    }

	private void scanRegisteredChannels() {
		int channelCount = 0;

		channelCount += scanChannelSource(ClientPlayNetworking::getGlobalReceivers, "play channels");
		channelCount += scanChannelSource(ClientConfigurationNetworking::getGlobalReceivers, "config channels");
		channelCount += scanChannelSource(ClientPlayNetworking::getReceived, "play received channels");
		channelCount += scanChannelSource(ClientPlayNetworking::getSendable, "play sendable channels");
		channelCount += scanChannelSource(ClientConfigurationNetworking::getReceived, "config received channels");
		channelCount += scanChannelSource(ClientConfigurationNetworking::getSendable, "config sendable channels");

		Hider.LOGGER.debug("[hiding] Scanned {} mod channels at startup", channelCount);
	}

	private int scanChannelSource(Supplier<Set<Identifier>> source, String label) {
		try {
			int count = 0;
			for (var channel : source.get()) {
				String owner = ModRegistry.resolveOwningModForChannel(channel.getNamespace(), channel.getPath());
				if (owner == null) continue;
				ModRegistry.recordChannel(owner, channel);
				count++;
			}
			return count;
		} catch (Exception e) {
			Hider.LOGGER.debug("[hiding] Could not scan {}: {}", label, e.getMessage());
			return 0;
		}
	}

	private void scanModsForLanguageFiles() {
		int modsWithLang = 0;
		int modsAdded = 0;
		
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String modId = mod.getMetadata().getId();

			if (ModRegistry.PLATFORM_MODS.contains(modId)) continue;
			if (mod.getContainingMod().isPresent()) continue;
			
			ModRegistry.ModInfo existingInfo = ModRegistry.getModInfo(modId);
			if (existingInfo != null && existingInfo.hasTranslationKeys()) {
				modsWithLang++;
				continue;
			}
			
			boolean found = false;
			for (Path rootPath : mod.getRootPaths()) {
				Path assetsDir = rootPath.resolve("assets");
				if (!Files.isDirectory(assetsDir)) continue;
				try (var nsStream = Files.list(assetsDir)) {
					for (Path nsDir : (Iterable<Path>) nsStream::iterator) {
						if (!Files.isDirectory(nsDir)) continue;
						Path langFile = nsDir.resolve("lang/en_us.json");
						if (Files.exists(langFile)) {
							found = true;
							try (InputStreamReader reader = new InputStreamReader(Files.newInputStream(langFile))) {
								JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
								int keyCount = 0;
								for (String key : json.keySet()) {
									ModRegistry.recordTranslationKey(modId, key);
									keyCount++;
								}
								if (keyCount > 0) {
									Hider.LOGGER.debug("[hiding] Fallback: Registered {} translation keys for mod '{}' (ns: {})", keyCount, modId, nsDir.getFileName());
									modsWithLang++;
									modsAdded++;
								}
							} catch (Exception e) {
								Hider.LOGGER.debug("[hiding] Could not read language file for {} ({}): {}", modId, langFile, e.getMessage());
							}
						}
					}
				} catch (Exception ignored) {}
			}
			
			if (!found && existingInfo != null && existingInfo.hasChannels()) {
				modsWithLang++;
			}
		}
		
		Hider.LOGGER.debug("[hiding] Fallback scan added {} mods with translation keys", modsAdded);
		Hider.LOGGER.debug("[ModRegistry] Total: {} whitelistable mods, {} translation keys, {} keybinds",
			modsWithLang, ModRegistry.getTranslationKeyCount(), ModRegistry.getKeybindCount());
	}
}
