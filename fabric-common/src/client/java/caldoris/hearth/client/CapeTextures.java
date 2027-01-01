package caldoris.hearth.client;

import caldoris.hearth.cape.Capes;
import caldoris.hearth.skin.SkinModelRenderer;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CapeTextures {
    private static final Map<Integer, ClientAsset.Texture> LOADED = new HashMap<>();

    private CapeTextures() {
    }

    public static PlayerSkin apply(UUID id, String name, PlayerSkin skin) {
        byte[] png = Capes.get(id, name);
        if (png == null || skin == null) {
            return skin;
        }
        ClientAsset.Texture cape = LOADED.computeIfAbsent(Arrays.hashCode(png), key -> load(key, png));
        return cape == null ? skin : new PlayerSkin(skin.body(), cape, cape, skin.model(), skin.secure());
    }

    private static ClientAsset.Texture load(int key, byte[] png) {
        try {
            NativeImage image = NativeImage.read(NativeImage.Format.RGBA, new ByteArrayInputStream(png));
            Identifier id = Identifier.fromNamespaceAndPath("hearth", "worn_cape/" + Integer.toHexString(key));
            Textures.register(id, "Hearth worn cape", image, false);
            return SkinModelRenderer.asset(id);
        } catch (IOException | RuntimeException e) {
            System.err.println("[Hearth] Couldn't load a cape: " + e);
            return null;
        }
    }
}
