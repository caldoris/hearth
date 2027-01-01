package caldoris.hearth.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Method;

public final class Textures {
    private Textures() {
    }

    public static void register(Identifier id, String label, NativeImage image, boolean smooth) {
        DynamicTexture texture = new DynamicTexture(() -> label, image);
        if (smooth) {
            smooth(texture);
        }
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    private static void smooth(Object texture) {
        try {
            for (Method m : texture.getClass().getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("setFilter") && p.length == 2 && p[0] == boolean.class && p[1] == boolean.class) {
                    m.invoke(texture, true, false);
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }
}
