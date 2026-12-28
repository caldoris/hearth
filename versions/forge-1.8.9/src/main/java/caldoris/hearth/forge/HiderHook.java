package caldoris.hearth.forge;

import caldoris.hearth.HearthConstants;
import caldoris.hearth.hiding.ChannelFilter;
import caldoris.hearth.hiding.HideReport;
import caldoris.hearth.modtools.ModHider;
import caldoris.hearth.platform.Platform;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.lang.reflect.Method;

public final class HiderHook {
    private static final String HANDLER_NAME = "hearth_mod_hider";
    private static final Object DROP = new Object();

    private int tickCounter;

    @SubscribeEvent
    public void onConnected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        ModHider hider = ModHider.get();
        HideReport report = null;
        try {
            hider.applyHiding();
            ModHider.Rules rules = hider.rules();
            Channel channel = event.manager.channel();
            boolean local = event.manager.isLocalChannel();
            report = new HideReport(local, rules.active, rules.disguise);
            report.setConnectionType(connectionTypeOf(event));
            if (local) {
                return;
            }
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get(HANDLER_NAME) == null) {
                ChannelDuplexHandler handler = new Interceptor(report);
                if (pipeline.get("packet_handler") != null) {
                    pipeline.addBefore("packet_handler", HANDLER_NAME, handler);
                } else {
                    pipeline.addLast(HANDLER_NAME, handler);
                }
            }
            report.markHooked();
        } catch (RuntimeException e) {
            if (report != null) {
                report.markError("couldn't attach to the connection (" + e + ")");
            }
            System.err.println("[Hearth] Couldn't hook the outgoing packets, so mod hiding won't work on this connection: " + e);
        } finally {
            if (report != null) {
                hider.setReport(report);
            }
        }
    }

    private static String connectionTypeOf(Object event) {
        try {
            Object value = event.getClass().getField("connectionType").get(event);
            return value == null ? null : String.valueOf(value);
        } catch (ReflectiveOperationException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++tickCounter % 20 != 0) {
            return;
        }
        HideReport report = ModHider.get().lastReport();
        if (report == null || report.warned()) {
            return;
        }
        String problem = report.problem(System.currentTimeMillis());
        if (problem != null) {
            report.markWarned();
            Platform.get().chatLine(HearthConstants.CHAT_PREFIX + "\u00a7cMod hiding isn't working here: your mods may be visible. Run /hearth hider.");
        }
    }

    private static final class Interceptor extends ChannelDuplexHandler {
        private final HideReport report;

        Interceptor(HideReport report) {
            this.report = report;
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            Object out = msg;
            try {
                if (msg instanceof C17PacketCustomPayload) {
                    out = rewriteVanilla((C17PacketCustomPayload) msg);
                } else if (Proxy.isProxy(msg)) {
                    out = rewriteProxy(msg);
                }
            } catch (RuntimeException e) {
                failed(e);
                out = msg;
            } catch (LinkageError e) {
                failed(e);
                out = msg;
            }
            if (out == DROP) {
                promise.setSuccess();
                return;
            }
            super.write(ctx, out, promise);
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            report.markClosed();
            super.channelInactive(ctx);
        }

        private void failed(Throwable e) {
            report.markError("a packet couldn't be rewritten (" + e + ")");
            System.err.println("[Hearth] Mod hiding failed to rewrite a packet, which was sent unchanged: " + e);
        }

        private Object rewriteVanilla(C17PacketCustomPayload packet) {
            String channel = packet.getChannelName();
            if (ChannelFilter.BRAND.equals(channel)) {
                byte[] data = readBytes(packet.getBufferData());
                String before = ChannelFilter.decodeBrand(data);
                if (!ModHider.get().rules().disguise) {
                    report.markBrand(before, before, false);
                    return packet;
                }
                report.markBrand(before, ChannelFilter.VANILLA_BRAND, true);
                return new C17PacketCustomPayload(ChannelFilter.BRAND, wrap(ChannelFilter.encodeBrand(ChannelFilter.VANILLA_BRAND)));
            }
            if (ChannelFilter.REGISTER.equals(channel)) {
                ModHider.Rules rules = ModHider.get().rules();
                ChannelFilter.Registered result = ChannelFilter.filterRegister(readBytes(packet.getBufferData()), rules.channelIds, rules.disguise);
                report.markRegister(result);
                if (result.drop) {
                    return DROP;
                }
                if (result.changed) {
                    return new C17PacketCustomPayload(ChannelFilter.REGISTER, wrap(result.payload));
                }
            }
            return packet;
        }

        private Object rewriteProxy(Object packet) {
            String channel = Proxy.channel(packet);
            if (!ChannelFilter.BRAND.equals(channel) && !ChannelFilter.REGISTER.equals(channel)) {
                return packet;
            }
            ByteBuf payload = Proxy.payload(packet);
            byte[] data = readBytes(payload);
            ModHider.Rules rules = ModHider.get().rules();
            if (ChannelFilter.BRAND.equals(channel)) {
                String before = ChannelFilter.decodeBrand(data);
                if (!rules.disguise) {
                    report.markBrand(before, before, false);
                    return packet;
                }
                report.markBrand(before, ChannelFilter.VANILLA_BRAND, true);
                replace(payload, ChannelFilter.encodeBrand(ChannelFilter.VANILLA_BRAND));
                return packet;
            }
            ChannelFilter.Registered result = ChannelFilter.filterRegister(data, rules.channelIds, rules.disguise);
            report.markRegister(result);
            if (result.drop) {
                return DROP;
            }
            if (result.changed) {
                replace(payload, result.payload);
            }
            return packet;
        }
    }

    private static final class Proxy {
        private static final String CLASS_NAME = "net.minecraftforge.fml.common.network.internal.FMLProxyPacket";
        private static volatile Method channelMethod;
        private static volatile Method payloadMethod;

        static boolean isProxy(Object msg) {
            return msg != null && CLASS_NAME.equals(msg.getClass().getName());
        }

        static String channel(Object packet) {
            try {
                if (channelMethod == null) {
                    channelMethod = packet.getClass().getMethod("channel");
                }
                return (String) channelMethod.invoke(packet);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("FMLProxyPacket.channel() isn't there: " + e);
            }
        }

        static ByteBuf payload(Object packet) {
            try {
                if (payloadMethod == null) {
                    payloadMethod = packet.getClass().getMethod("payload");
                }
                return (ByteBuf) payloadMethod.invoke(packet);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("FMLProxyPacket.payload() isn't there: " + e);
            }
        }
    }

    private static byte[] readBytes(ByteBuf buffer) {
        byte[] bytes = new byte[buffer.readableBytes()];
        buffer.getBytes(buffer.readerIndex(), bytes);
        return bytes;
    }

    private static PacketBuffer wrap(byte[] bytes) {
        ByteBuf raw = Unpooled.buffer(Math.max(bytes.length, 16));
        raw.writeBytes(bytes);
        return new PacketBuffer(raw);
    }

    private static void replace(ByteBuf buffer, byte[] bytes) {
        buffer.clear();
        buffer.writeBytes(bytes);
    }
}
