package caldoris.hearth.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.util.ResourceLocation;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public final class HeadSkins {
    private static final class Entry {
        volatile ResourceLocation skin;
        volatile boolean loading;
        volatile long nextTry;
        int attempts;
    }

    private static final Map<UUID, Entry> ENTRIES = new ConcurrentHashMap<UUID, Entry>();
    private static final ExecutorService LOOKUPS = Executors.newFixedThreadPool(2, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "hearth-skin-lookup");
            t.setDaemon(true);
            return t;
        }
    });

    private HeadSkins() {
    }

    private static ResourceLocation skinFor(final UUID uuid, final String name) {
        Minecraft mc = Minecraft.getMinecraft();
        NetHandlerPlayClient net = mc.getNetHandler();
        if (net != null) {
            NetworkPlayerInfo info = net.getPlayerInfo(uuid);
            if (info != null && info.hasLocationSkin()) {
                return info.getLocationSkin();
            }
        }
        final Entry entry = ENTRIES.computeIfAbsent(uuid, k -> new Entry());
        long now = System.currentTimeMillis();
        if (entry.skin == null && !entry.loading && now >= entry.nextTry) {
            entry.loading = true;
            LOOKUPS.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        final Minecraft game = Minecraft.getMinecraft();
                        GameProfile profile = new GameProfile(uuid, name);
                        profile = game.getSessionService().fillProfileProperties(profile, false);
                        final MinecraftProfileTexture texture = game.getSessionService().getTextures(profile, false).get(MinecraftProfileTexture.Type.SKIN);
                        if (texture == null) {
                            retryLater(entry);
                            return;
                        }
                        game.addScheduledTask(new Runnable() {
                            @Override
                            public void run() {
                                game.getSkinManager().loadSkin(texture, MinecraftProfileTexture.Type.SKIN, new SkinManager.SkinAvailableCallback() {
                                    @Override
                                    public void skinAvailable(MinecraftProfileTexture.Type type, ResourceLocation location, MinecraftProfileTexture profileTexture) {
                                        entry.skin = location;
                                        entry.loading = false;
                                    }
                                });
                            }
                        });
                    } catch (RuntimeException e) {
                        retryLater(entry);
                    }
                }
            });
        }
        return entry.skin != null ? entry.skin : DefaultPlayerSkin.getDefaultSkin(uuid);
    }

    private static void retryLater(Entry entry) {
        entry.attempts++;
        entry.nextTry = System.currentTimeMillis() + Math.min(120000L, 5000L * entry.attempts);
        entry.loading = false;
    }

    public static void drawFace(UUID uuid, String name, int x, int y, int size) {
        ResourceLocation skin = skinFor(uuid, name);
        Minecraft.getMinecraft().getTextureManager().bindTexture(skin);
        GlStateManager.enableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
        Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
    }
}
