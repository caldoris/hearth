package caldoris.hearth.hiding;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class HookCheck {
    private record Hook(String hookName, String targetClass, String[] methods, String[] calls) {
    }

    private static final Hook[] HOOKS = {
            new Hook("Fabric network handler", "net.fabricmc.fabric.impl.networking.AbstractChanneledNetworkAddon",
                    new String[]{"handle(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)Z"}, new String[]{}),
            new Hook("Channel announcement", "net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl",
                    new String[]{"handleConfigurationFinished"}, new String[]{}),
            new Hook("Client brand", "net.minecraft.client.ClientBrandRetriever", new String[]{"getClientModName"}, new String[]{}),
            new Hook("Connection filter", "net.minecraft.network.Connection",
                    new String[]{"channelActive", "channelInactive", "configurePacketHandler", "send(Lnet/minecraft/network/protocol/Packet;)V"}, new String[]{}),
            new Hook("Language access", "net.minecraft.client.resources.language.ClientLanguage", new String[]{}, new String[]{}),
            new Hook("Language loading", "net.minecraft.client.resources.language.ClientLanguage",
                    new String[]{"loadFrom", "appendFrom"}, new String[]{"Lnet/minecraft/locale/Language;loadFromJson(Ljava/io/InputStream;Ljava/util/function/BiConsumer;)V"}),
            new Hook("Join tracking", "net.minecraft.client.multiplayer.ClientPacketListener",
                    new String[]{"handleBundlePacket", "handleLogin", "close"}, new String[]{"Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"}),
            new Hook("Chat component codec", "net.minecraft.network.chat.ComponentSerialization",
                    new String[]{}, new String[]{"Lcom/mojang/serialization/Codec;recursive(Ljava/lang/String;Ljava/util/function/Function;)Lcom/mojang/serialization/Codec;"}),
            new Hook("Deprecated translations", "net.minecraft.locale.DeprecatedTranslationsInfo", new String[]{"applyToMap"}, new String[]{}),
            new Hook("Keybind registration", "net.fabricmc.fabric.impl.client.keymapping.KeyMappingRegistryImpl", new String[]{"registerKeyMapping"}, new String[]{}),
            new Hook("Keybind text", "net.minecraft.network.chat.contents.KeybindContents",
                    new String[]{"getNestedComponent"}, new String[]{"Ljava/util/function/Supplier;get()Ljava/lang/Object;"}),
            new Hook("Known packs", "net.minecraft.client.multiplayer.KnownPacksManager", new String[]{"trySelectingPacks"}, new String[]{}),
            new Hook("Packet decoding", "net.minecraft.network.PacketDecoder", new String[]{"decode"},
                    new String[]{"Lnet/minecraft/network/codec/StreamCodec;decode(Ljava/lang/Object;)Ljava/lang/Object;"}),
            new Hook("Packet handling", "net.minecraft.network.PacketProcessor$ListenerAndPacket", new String[]{"handle"},
                    new String[]{"Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"}),
            new Hook("Packet utilities", "net.minecraft.network.protocol.PacketUtils", new String[]{}, new String[]{}),
            new Hook("Fabric payload types", "net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl",
                    new String[]{"get(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload$TypeAndCodec;"}, new String[]{}),
            new Hook("Built-in packs", "net.fabricmc.fabric.impl.resource.ResourceLoaderImpl", new String[]{"registerBuiltinPack"}, new String[]{}),
            new Hook("Translatable text", "net.minecraft.network.chat.contents.TranslatableContents", new String[]{"decompose"},
                    new String[]{"Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;)Ljava/lang/String;",
                            "Lnet/minecraft/locale/Language;getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"})
    };

    private static List<String> problems;

    private HookCheck() {
    }

    public static synchronized List<String> problems() {
        if (problems == null) {
            problems = new ArrayList<>();
            ClassLoader loader = net.minecraft.client.Minecraft.class.getClassLoader();
            for (Hook hook : HOOKS) {
                Class<?> target;
                try {
                    target = Class.forName(hook.targetClass(), false, loader);
                } catch (ReflectiveOperationException | LinkageError e) {
                    problems.add(hook.hookName());
                    continue;
                }
                boolean ok = true;
                for (String method : hook.methods()) {
                    ok &= hasMethod(target, method);
                }
                for (String call : hook.calls()) {
                    int semicolon = call.indexOf(';');
                    String owner = call.substring(1, semicolon).replace('/', '.');
                    try {
                        ok &= hasMethod(Class.forName(owner, false, loader), call.substring(semicolon + 1));
                    } catch (ReflectiveOperationException | LinkageError e) {
                        ok = false;
                    }
                }
                if (!ok) {
                    problems.add(hook.hookName());
                }
            }
            if (!problems.isEmpty()) {
                Hider.LOGGER.warn("[Hearth] The Mod Hider does not fit this game version; these parts don't match: {}", String.join(", ", problems));
            }
        }
        return problems;
    }

    public static boolean healthy() {
        return problems().isEmpty();
    }

    private static boolean hasMethod(Class<?> type, String nameAndDescriptor) {
        if (nameAndDescriptor.equals("<clinit>") || nameAndDescriptor.equals("...")) {
            return true;
        }
        int paren = nameAndDescriptor.indexOf('(');
        String name = paren < 0 ? nameAndDescriptor : nameAndDescriptor.substring(0, paren);
        int parameters = paren < 0 ? -1 : parameterCount(nameAndDescriptor.substring(paren + 1, nameAndDescriptor.indexOf(')')));
        Set<Class<?>> seen = new HashSet<>();
        List<Class<?>> queue = new ArrayList<>();
        queue.add(type);
        while (!queue.isEmpty()) {
            Class<?> current = queue.remove(queue.size() - 1);
            if (current == null || !seen.add(current)) {
                continue;
            }
            try {
                for (Method method : current.getDeclaredMethods()) {
                    if (method.getName().equals(name) && (parameters < 0 || method.getParameterCount() == parameters)) {
                        return true;
                    }
                }
            } catch (LinkageError e) {
            }
            queue.add(current.getSuperclass());
            for (Class<?> parent : current.getInterfaces()) {
                queue.add(parent);
            }
        }
        return false;
    }

    private static int parameterCount(String descriptorParameters) {
        int count = 0;
        for (int i = 0; i < descriptorParameters.length(); i++) {
            char c = descriptorParameters.charAt(i);
            while (c == '[') {
                c = descriptorParameters.charAt(++i);
            }
            if (c == 'L') {
                i = descriptorParameters.indexOf(';', i);
            }
            count++;
        }
        return count;
    }
}
