package caldoris.hearth.forge;

import caldoris.hearth.social.SocialService;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

public final class ChatLock {
    private static final String HANDLER_NAME = "hearth_chat_lock";

    @SubscribeEvent
    public void onConnected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        try {
            Channel channel = event.manager.channel();
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get(HANDLER_NAME) != null) {
                return;
            }
            ChannelDuplexHandler handler = new Interceptor();
            if (pipeline.get("packet_handler") != null) {
                pipeline.addBefore("packet_handler", HANDLER_NAME, handler);
            } else {
                pipeline.addLast(HANDLER_NAME, handler);
            }
        } catch (RuntimeException e) {
            System.err.println("[Hearth] Couldn't hook outgoing chat, so chat-locking won't work on this connection: " + e);
        }
    }

    private static final class Interceptor extends ChannelDuplexHandler {
        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof C01PacketChatMessage) {
                String message = ((C01PacketChatMessage) msg).getMessage();
                boolean swallow;
                try {
                    swallow = message != null && !message.startsWith("/") && SocialService.get().interceptOutgoingChatIfLocked(message);
                } catch (RuntimeException e) {
                    swallow = false;
                }
                if (swallow) {
                    promise.setSuccess();
                    return;
                }
            }
            super.write(ctx, msg, promise);
        }
    }
}
