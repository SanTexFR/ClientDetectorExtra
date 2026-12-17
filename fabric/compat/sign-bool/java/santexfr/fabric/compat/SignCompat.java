package santexfr.fabric.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

/** Panneaux pour Minecraft 26.1 et 26.2 (face avant en booléen, tableaux). */
public final class SignCompat{
    private SignCompat(){}

    /** Envoie un panneau qui n'existe que chez le client et ouvre son éditeur (4 lignes). */
    public static void openFakeSign(@NotNull ServerPlayer p,@NotNull BlockPos pos,@NotNull List<Component> lines){
        final BlockState state=Blocks.OAK_SIGN.defaultBlockState();
        final SignBlockEntity sign=new SignBlockEntity(pos,state);
        sign.setLevel(p.level());
        final Component[] array=lines.toArray(new Component[0]);
        sign.setText(new SignText(array,array,DyeColor.BLACK,false),true);
        p.connection.send(new ClientboundBlockUpdatePacket(pos,state));
        p.connection.send(ClientboundBlockEntityDataPacket.create(sign));
        p.connection.send(new ClientboundOpenSignEditorPacket(pos,true));
    }

    public static @NotNull BlockPos pos(@NotNull ServerboundSignUpdatePacket packet){
        return packet.getPos();
    }

    public static @NotNull List<String> lines(@NotNull ServerboundSignUpdatePacket packet){
        return Arrays.asList(packet.getLines());
    }
}
