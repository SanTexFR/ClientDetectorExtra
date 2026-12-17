package santexfr.fabric.mixin;

import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import santexfr.fabric.FabricSignProbe;
import santexfr.fabric.compat.SignCompat;

/** Intercepte la réponse du client à la sonde par panneau (le panneau n'existe pas réellement). */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin{
    @Shadow
    public ServerPlayer player;

    @Inject(method="handleSignUpdate",at=@At("HEAD"),cancellable=true)
    private void clientdetectorextra$onSignUpdate(ServerboundSignUpdatePacket packet,CallbackInfo ci){
        if(FabricSignProbe.onSignUpdate(player,SignCompat.pos(packet),SignCompat.lines(packet)))ci.cancel();
    }
}
