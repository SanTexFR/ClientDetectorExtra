package santexfr.utils;

import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.ProxyProtocol;
import santexfr.common.VerdictStore;
import santexfr.internal.Verdicts;

/** Envoie des demandes au proxy Velocity (ex : appliquer un ban avec le plugin de sanctions du proxy). */
public final class ProxyBridge{
    private ProxyBridge(){}

    public static void register(@NotNull ClientDetectorExtra plugin){
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin,ProxyProtocol.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin,ProxyProtocol.CHANNEL,(channel,player,data)->onMessage(player,data));
    }

    /**
     * Verdict envoyé par le proxy. Un joueur pourrait forger ce message sur sa propre connexion : il n'est donc
     * appliqué qu'au joueur qui l'a envoyé, et seulement si le réseau est activé (le verdict ne fait que monter).
     */
    private static void onMessage(@NotNull Player player,byte[] data){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        if(!inst.getConfig().getBoolean("network.enabled",false))return;
        final ProxyProtocol.Message m=ProxyProtocol.decode(data);
        if(m==null||!m.type().equals(ProxyProtocol.VERDICT)||!m.player().equalsIgnoreCase(player.getName()))return;
        final int sep=m.value().indexOf('|');
        try{
            final VerdictStore.Level level=VerdictStore.Level.valueOf(sep>0?m.value().substring(0,sep):m.value());
            final String reasons=sep>0?m.value().substring(sep+1):"";
            if(level!=VerdictStore.Level.CLEAN)Verdicts.flag(player,level,"proxy: "+reasons);
        }catch(IllegalArgumentException ignored){}
    }

    /** Envoie une alerte staff au proxy (via n'importe quel joueur connecté : les messages passent par une connexion). */
    public static void sendAlert(@NotNull String legacyMessage){
        final Player carrier=Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if(carrier==null)return;
        final String json=GsonComponentSerializer.gson().serialize(LegacyComponentSerializer.legacySection().deserialize(legacyMessage));
        final byte[] data=ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.ALERT,"",json));
        ClientDetectorExtra.getServerImplementation().entity(carrier).run(()->
                carrier.sendPluginMessage(ClientDetectorExtra.getInstance(),ProxyProtocol.CHANNEL,data));
    }

    /** Le message passe par la connexion du joueur : il doit être en ligne. */
    public static void requestBan(@NotNull Player p,@NotNull String actionValue){
        final byte[] data=ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.BAN,p.getName(),actionValue));
        ClientDetectorExtra.getServerImplementation().entity(p).run(()->
                p.sendPluginMessage(ClientDetectorExtra.getInstance(),ProxyProtocol.CHANNEL,data));
    }
}
