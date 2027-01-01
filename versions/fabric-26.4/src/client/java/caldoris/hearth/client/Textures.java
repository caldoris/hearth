package caldoris.hearth.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Supplier;

public final class Textures {
    private Textures() {
    }

    public static void register(Identifier id, String label, NativeImage image, boolean smooth) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = image.getPixel(x, y);
            }
        }
        image.close();
        Supplier<Object> prepare = () -> {
            NativeImage copy = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    copy.setPixel(x, y, pixels[y * width + x]);
                }
            }
            return proxy(TextureProvider.IntermediaryResources.class, new State(copy));
        };
        InvocationHandler handler = (self, method, args) -> {
            switch (method.getName()) {
                case "prepareState", "missingState" -> {
                    return prepare.get();
                }
                case "createTexture" -> {
                    FilterMode filter = smooth ? FilterMode.LINEAR : FilterMode.NEAREST;
                    GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
                            AddressMode.CLAMP_TO_EDGE, filter, filter, false);
                    Supplier<String> name = () -> label;
                    NativeImage copy = ((State) Proxy.getInvocationHandler(args[0])).image;
                    TextureResources made = TextureResources.from2dImage(name, copy, sampler);
                    copy.close();
                    return made;
                }
                case "releaseTexture" -> {
                    ((TextureResources) args[0]).close();
                    return null;
                }
                case "dumpContents" -> {
                    return null;
                }
                default -> {
                    return common(self, method, args);
                }
            }
        };
        Minecraft.getInstance().getTextureManager().registerProvider(id, (TextureProvider) proxy(TextureProvider.class, handler));
    }

    private static final class State implements InvocationHandler {
        private final NativeImage image;

        private State(NativeImage image) {
            this.image = image;
        }

        @Override
        public Object invoke(Object self, Method method, Object[] args) throws Throwable {
            if (method.getName().equals("close")) {
                image.close();
                return null;
            }
            return common(self, method, args);
        }
    }

    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static Object common(Object self, Method method, Object[] args) throws Throwable {
        if (method.getName().equals("hashCode")) {
            return System.identityHashCode(self);
        }
        if (method.getName().equals("equals")) {
            return self == args[0];
        }
        if (method.getName().equals("toString")) {
            return "Hearth texture";
        }
        return method.isDefault() ? InvocationHandler.invokeDefault(self, method, args) : null;
    }
}
