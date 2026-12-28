package caldoris.hearth.hiding.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import caldoris.hearth.hiding.detection.PacketContext;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.codec.StreamCodec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PacketDecoder.class)
public class PacketDecoderMixin {

    @WrapOperation(
        method = "decode",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/codec/StreamCodec;decode(Ljava/lang/Object;)Ljava/lang/Object;")
    )
    private Object hider$wrapDecode(StreamCodec instance, Object buffer, Operation<Object> original) {
        PacketContext.setProcessingPacket(true);
        PacketContext.setDecodingPayload(true);
        try {
            return original.call(instance, buffer);
        } finally {
            PacketContext.setDecodingPayload(false);
            PacketContext.setProcessingPacket(false);
        }
    }
}
