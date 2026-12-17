package santexfr.utils;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.ProxyProtocol;

/** Envoie des demandes au proxy Velocity (ex : appliquer un ban avec le plugin de sanctions du proxy). */
public final class ProxyBridge{
    private ProxyBridge(){}

    public static void register(@NotNull ClientDetectorExtra plugin){
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin,ProxyProtocol.CHANNEL);
    }

    /** Le message passe par la connexion du joueur : il doit être en ligne. */
    public static void requestBan(@NotNull Player p,@NotNull String actionValue){
        final byte[] data=ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.BAN,p.getName(),actionValue));
        ClientDetectorExtra.getServerImplementation().entity(p).run(()->
                p.sendPluginMessage(ClientDetectorExtra.getInstance(),ProxyProtocol.CHANNEL,data));
    }
}
