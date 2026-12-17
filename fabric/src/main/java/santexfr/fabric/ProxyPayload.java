package santexfr.fabric;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import santexfr.common.ProxyProtocol;

/** Message brut envoyé au proxy Velocity sur le canal clientdetector:main (intercepté par le proxy). */
public record ProxyPayload(byte[] data) implements CustomPacketPayload{
    public static final Type<ProxyPayload> TYPE=new Type<>(Identifier.parse(ProxyProtocol.CHANNEL));
    public static final StreamCodec<RegistryFriendlyByteBuf,ProxyPayload> CODEC=StreamCodec.of(
            (buf,payload)->buf.writeBytes(payload.data()),
            buf->{
                final byte[] bytes=new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                return new ProxyPayload(bytes);
            });

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type(){
        return TYPE;
    }
}
