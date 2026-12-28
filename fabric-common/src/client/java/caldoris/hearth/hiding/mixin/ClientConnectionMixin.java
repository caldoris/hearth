package caldoris.hearth.hiding.mixin;

import caldoris.hearth.hiding.Hider;
import caldoris.hearth.hiding.config.HiderConfig;
import caldoris.hearth.hiding.tracking.ModRegistry;
import caldoris.hearth.hiding.util.LocalAddressUtil;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static caldoris.hearth.hiding.config.HiderConstants.Channels.*;

@Mixin(Connection.class)
public class ClientConnectionMixin {
    @Shadow
    private Channel channel;
    
    @Inject(method = "channelActive", at = @At("HEAD"))
    private void hider$onChannelActive(ChannelHandlerContext context, CallbackInfo ci) {
        try {
            if (context.channel() != null && context.channel().remoteAddress() != null) {
                java.net.SocketAddress addr = context.channel().remoteAddress();
                if (addr instanceof java.net.InetSocketAddress inetSocketAddress) {
                    LocalAddressUtil.serverAddress = inetSocketAddress.getAddress().getHostAddress();
                    Hider.LOGGER.debug("[Hider] Connected to server: {}", LocalAddressUtil.serverAddress);
                } else {
                    LocalAddressUtil.serverAddress = null;
                }
            }
        } catch (Exception e) {
            Hider.LOGGER.debug("[Hider] Failed to track server address on connect: {}", e.getMessage());
            LocalAddressUtil.serverAddress = null;
        }
    }
    
    @Inject(method = "channelInactive", at = @At("HEAD"))
    private void hider$onChannelInactive(ChannelHandlerContext context, CallbackInfo ci) {
        Hider.LOGGER.debug("[Hider] Disconnected from server");
        LocalAddressUtil.serverAddress = null;
    }
    
    @Unique
    private static final AtomicBoolean hider$logged = new AtomicBoolean(false);
    
    @Unique
    private volatile boolean hider$pipelineHandlerInstalled = false;
    
    @Unique
    private static final ThreadLocal<Boolean> hider$sending = ThreadLocal.withInitial(() -> false);
    
    @Unique
    private void hider$ensurePipelineHandler() {
        if (hider$pipelineHandlerInstalled || channel == null) {
            return;
        }

        try {
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get("hider_filter") == null) {
                pipeline.addAfter("encoder", "hider_filter", new HiderPacketFilter());
                hider$pipelineHandlerInstalled = true;
                Hider.LOGGER.debug("[Hider] Installed Netty pipeline filter (after encoder)");
            }
        } catch (Exception e) {
            Hider.LOGGER.error("[Hider] Failed to install pipeline handler: {}", e.getMessage(), e);
        }
    }

    @Unique
    private static class HiderPacketFilter extends ChannelOutboundHandlerAdapter {
        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (!(msg instanceof Packet<?> packet)) {
                ctx.write(msg, promise);
                return;
            }
            
            if (!(packet instanceof ServerboundCustomPayloadPacket customPayloadPacket)) {
                ctx.write(msg, promise);
                return;
            }
            
            CustomPacketPayload payload = customPayloadPacket.payload();
            Identifier payloadId = payload.type().id();

            if (payload instanceof RegistrationPayload registrationPayload) {
                String namespace = payloadId.getNamespace();
                String path = payloadId.getPath();
                if (MINECRAFT.equals(namespace) && REGISTER.equals(path)) {
                    hider$trackChannelsFromPayload(registrationPayload.channels());
                }
            }

            HiderConfig config = HiderConfig.getInstance();
            if (!config.shouldSpoofChannels()) {
                ctx.write(msg, promise);
                return;
            }

            if (payload instanceof BrandPayload) {
                ctx.write(msg, promise);
                return;
            }

            if (config.getSettings().isVanillaMode()) {
                Hider.LOGGER.debug("[Hider] VANILLA MODE (pipeline) - Blocking: {}", payloadId);
                promise.setSuccess();
                return;
            }

            if (config.getSettings().isFabricMode()) {
                String namespace = payloadId.getNamespace();
                String path = payloadId.getPath();

                if (MINECRAFT.equals(namespace) && (REGISTER.equals(path) || UNREGISTER.equals(path))) {
                    if (payload instanceof RegistrationPayload registrationPayload) {
                        List<Identifier> filtered = registrationPayload.channels().stream()
                            .filter(ModRegistry::isWhitelistedChannel)
                            .toList();
                        
                        Hider.LOGGER.debug("[Hider] FABRIC MODE (pipeline) - Filtered channels: {} -> {}", 
                            registrationPayload.channels().size(), filtered.size());
                        
                        if (filtered.isEmpty()) {
                            promise.setSuccess();
                            return;
                        }
                        
                        RegistrationPayload newPayload = hider$createRegistrationPayload(registrationPayload, new ArrayList<>(filtered));
                        if (newPayload != null) {
                            ctx.write(new ServerboundCustomPayloadPacket(newPayload), promise);
                            return;
                        }
                    }
                    promise.setSuccess();
                    return;
                }

                if (ModRegistry.isWhitelistedChannel(payloadId)) {
                    ctx.write(msg, promise);
                    return;
                }

                Hider.LOGGER.debug("[Hider] FABRIC MODE (pipeline) - Blocking mod channel: {}", payloadId);
                promise.setSuccess();
                return;
            }
            
            ctx.write(msg, promise);
        }
    }

    @Inject(method = "configurePacketHandler", at = @At("TAIL"))
    private void onConfigurePacketHandler(CallbackInfo ci) {
        hider$ensurePipelineHandler();
    }
    
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void onSend(Packet<?> packet, CallbackInfo ci) {
        hider$ensurePipelineHandler();
        
        if (hider$logged.compareAndSet(false, true)) {
            Hider.LOGGER.debug("[Hider] Connection.send mixin active!");
        }
        handleOutgoingPacket(packet, ci, (Connection)(Object)this);
    }
    
    @Unique
    private void handleOutgoingPacket(Packet<?> packet, CallbackInfo ci, Connection connection) {
        if (hider$sending.get()) {
            return;
        }

        if (!(packet instanceof ServerboundCustomPayloadPacket customPayloadPacket)) {
            return;
        }

        CustomPacketPayload payload = customPayloadPacket.payload();
        Identifier payloadId = payload.type().id();

        if (payload instanceof RegistrationPayload registrationPayload) {
            String namespace = payloadId.getNamespace();
            String path = payloadId.getPath();
            if (MINECRAFT.equals(namespace) && REGISTER.equals(path)) {
                hider$trackChannelsFromPayload(registrationPayload.channels());
            }
        }

        HiderConfig config = HiderConfig.getInstance();
        if (!config.shouldSpoofChannels()) {
            return;
        }

        if (payload instanceof BrandPayload) {
            return;
        }
        
        if (config.getSettings().isVanillaMode()) {
            Hider.LOGGER.debug("[Hider] VANILLA MODE - Blocking: {}", payloadId);
            ci.cancel();
            return;
        }
        
        if (config.getSettings().isFabricMode()) {
            String namespace = payloadId.getNamespace();
            String path = payloadId.getPath();
            
            if (MINECRAFT.equals(namespace) && (REGISTER.equals(path) || UNREGISTER.equals(path))) {
                if (payload instanceof RegistrationPayload registrationPayload) {
                    hider$handleMinecraftRegisterForFabric(registrationPayload, ci, connection);
                } else {
                    Hider.LOGGER.warn("[Hider] Blocking unknown {}: {}",
                        payloadId, payload.getClass().getName());
                    ci.cancel();
                }
                return;
            }

            if (MINECRAFT.equals(namespace) && MCO.equals(path)) {
                Hider.LOGGER.debug("[Hider] Blocking minecraft:mco to match stock Fabric");
                ci.cancel();
                return;
            }
            
            if (ModRegistry.isWhitelistedChannel(payloadId)) {
                return;
            }

            Hider.LOGGER.debug("[Hider] FABRIC MODE - Blocking mod channel: {}", payloadId);
            ci.cancel();
            return;
        }
    }

    @Unique
    private void hider$handleMinecraftRegisterForFabric(RegistrationPayload original, CallbackInfo ci, Connection connection) {
        List<Identifier> originalChannels = original.channels();
        
        hider$trackAllChannels(originalChannels);
        
        List<Identifier> filteredChannels = originalChannels.stream()
            .filter(ModRegistry::isWhitelistedChannel)
            .toList();
        
        Hider.LOGGER.debug("[Hider] FABRIC MODE - Filtered channels: {} -> {}", 
            originalChannels.size(), filteredChannels.size());
        
        ci.cancel();
        
        if (filteredChannels.isEmpty()) {
            return;
        }
        
        RegistrationPayload filteredPayload = hider$createRegistrationPayload(original, new ArrayList<>(filteredChannels));
        if (filteredPayload == null) {
            Hider.LOGGER.error("[Hider] Could not create filtered RegistrationPayload");
            return;
        }
        
        hider$sending.set(true);
        try {
            connection.send(new ServerboundCustomPayloadPacket(filteredPayload));
        } finally {
            hider$sending.set(false);
        }
    }

    @Unique
    private void hider$trackAllChannels(List<Identifier> channels) {
        hider$trackChannelsFromPayload(channels);
    }

    @Unique
    private static void hider$trackChannelsFromPayload(List<Identifier> channels) {
        if (channels == null || channels.isEmpty()) return;
        Hider.LOGGER.debug("[Hider] Tracking {} channels from minecraft:register packet", channels.size());
        for (Identifier channel : channels) {
            String namespace = channel.getNamespace();

            if ("c".equals(namespace)) {
                continue;
            }

            if ("minecraft".equals(namespace)) {
                String owner = ModRegistry.resolveOwningModForChannel(namespace, channel.getPath());
                if (owner != null) {
                    ModRegistry.recordChannel(owner, channel);
                }
                continue;
            }

            Set<String> resolvedModIds = ModRegistry.resolveModIdsForNamespace(namespace);
            if (!resolvedModIds.isEmpty()) {
                for (String modId : resolvedModIds) {
                    ModRegistry.recordChannel(modId, channel);
                }
            } else {
                ModRegistry.recordChannel(namespace, channel);
            }
        }
    }
    
    @Unique
    private static RegistrationPayload hider$createRegistrationPayload(RegistrationPayload original, List<Identifier> channels) {
        try {
            for (Constructor<?> constructor : RegistrationPayload.class.getDeclaredConstructors()) {
                if (constructor.getParameterCount() == 2) {
                    constructor.setAccessible(true);
                    try {
                        return (RegistrationPayload) constructor.newInstance(original.type(), channels);
                    } catch (Exception e1) {
                        try {
                            return (RegistrationPayload) constructor.newInstance(channels, original.type());
                        } catch (Exception e2) {
                            Hider.LOGGER.debug("[Hider] Failed parameter order attempt: {}", e2.getMessage());
                        }
                    }
                }
            }
        } catch (Exception e) {
            Hider.LOGGER.error("[Hider] Failed to create RegistrationPayload: {}", e.getMessage(), e);
        }
        Hider.LOGGER.warn("[Hider] Unable to create RegistrationPayload - no compatible constructor found");
        return null;
    }
}
