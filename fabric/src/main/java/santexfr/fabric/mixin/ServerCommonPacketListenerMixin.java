package santexfr.fabric.mixin;

import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.players.NameAndId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import santexfr.fabric.FabricDetector;

/** Récupère le brand envoyé par le client (paquet minecraft:brand), en configuration comme en jeu. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerMixin{
    @Inject(method="handleCustomPayload",at=@At("HEAD"))
    private void clientdetectorextra$onCustomPayload(ServerboundCustomPayloadPacket packet,CallbackInfo ci){
        if(packet.payload() instanceof BrandPayload brand){
            final NameAndId owner=new NameAndId(((ServerCommonPacketListenerImpl)(Object)this).getOwner());
            FabricDetector.onBrand(owner.id(),owner.name(),brand.brand());
        }
    }
}
