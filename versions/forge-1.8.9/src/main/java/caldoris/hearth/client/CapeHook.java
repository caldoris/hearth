package caldoris.hearth.client;

import caldoris.hearth.cape.CapeRender;
import caldoris.hearth.cape.Capes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CapeHook {
    private static final Map<Integer, ResourceLocation> LOADED = new HashMap<Integer, ResourceLocation>();
    private static Field capeField;

    private CapeHook() {
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.getNetHandler() == null) {
            return;
        }
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
            if (info == null) {
                continue;
            }
            byte[] png = Capes.get(player.getUniqueID(), player.getGameProfile().getName());
            if (png == null) {
                continue;
            }
            int key = Arrays.hashCode(png);
            ResourceLocation cape = LOADED.get(key);
            if (cape == null) {
                BufferedImage image = CapeRender.read(png);
                if (image == null) {
                    continue;
                }
                cape = mc.getTextureManager().getDynamicTextureLocation("hearth_cape", new DynamicTexture(image));
                LOADED.put(key, cape);
            }
            set(info, cape);
        }
    }

    private static void set(NetworkPlayerInfo info, ResourceLocation cape) {
        try {
            if (capeField == null) {
                List<Field> textures = new ArrayList<Field>();
                for (Field field : NetworkPlayerInfo.class.getDeclaredFields()) {
                    if (field.getType() == ResourceLocation.class) {
                        textures.add(field);
                    }
                }
                capeField = textures.get(1);
                capeField.setAccessible(true);
            }
            capeField.set(info, cape);
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't put a cape on a player: " + e);
        }
    }
}
