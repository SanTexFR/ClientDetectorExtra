package santexfr.internal;

import io.papermc.paper.event.packet.UncheckedSignChangeEvent;
import io.papermc.paper.math.Position;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.Settings;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sonde par panneau (expérimental) : le serveur envoie un panneau invisible contenant des clés de traduction
 * de mods, ouvre puis ferme aussitôt l'éditeur. Un client vanilla renvoie la clé telle quelle, un client
 * qui a le mod renvoie le texte traduit (ou la touche associée) : le mod est alors détecté.
 * Ne fonctionne que pour les mods qui ont un fichier de langue, et certains clients bloquent la technique.
 * Nécessite Paper 1.21.4+ (UncheckedSignChangeEvent) : n'est enregistré que si l'API existe.
 */
public final class SignProbe implements Listener{
    private static final int KEYS_PER_SIGN=3;
    private static final PlainTextComponentSerializer PLAIN=PlainTextComponentSerializer.plainText();

    /** Sonde en cours pour un joueur : position, nonce et clés envoyées (ligne -> clé). */
    private record Pending(@NotNull Location location,@NotNull String nonce,@NotNull List<String> keys){}

    private final Map<UUID,Pending> pending=new ConcurrentHashMap<>();
    private final Map<UUID,Deque<List<String>>> queues=new ConcurrentHashMap<>();

    /** true si le serveur fournit l'API nécessaire. */
    public static boolean isSupported(){
        try{
            Class.forName("io.papermc.paper.event.packet.UncheckedSignChangeEvent");
            Player.class.getMethod("openVirtualSign",Position.class,Side.class);
            return true;
        }catch(Throwable t){
            return false;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e){
        final Settings st=ClientDetectorExtra.getInstance().getSettings();
        if(!st.signProbeEnabled||st.signProbeKeys.isEmpty())return;
        if(e.getPlayer().hasPermission("clientdetector.bypass.probe"))return;
        final Player p=e.getPlayer();
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->start(p),Math.max(20L,st.signProbeDelaySeconds*20L));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        pending.remove(e.getPlayer().getUniqueId());
        queues.remove(e.getPlayer().getUniqueId());
    }

    /** Lance la sonde (toutes les clés configurées, par paquets de 3). */
    public void start(@NotNull Player p){
        final List<String> keys=new ArrayList<>(ClientDetectorExtra.getInstance().getSettings().signProbeKeys.keySet());
        final Deque<List<String>> queue=new ArrayDeque<>();
        for(int i=0;i<keys.size();i+=KEYS_PER_SIGN)queue.add(keys.subList(i,Math.min(i+KEYS_PER_SIGN,keys.size())));
        queues.put(p.getUniqueId(),queue);
        next(p);
    }

    private void next(@NotNull Player p){
        final Deque<List<String>> queue=queues.get(p.getUniqueId());
        if(queue==null||queue.isEmpty()||!p.isOnline()){
            queues.remove(p.getUniqueId());
            return;
        }
        final List<String> keys=queue.poll();
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();

        //Panneau invisible quelques blocs sous le joueur (dans les limites du monde)
        final Location loc=p.getLocation().getBlock().getLocation();
        loc.setY(Math.max(p.getWorld().getMinHeight(),Math.min(p.getWorld().getMaxHeight()-1,loc.getBlockY()-5)));

        final String nonce=Integer.toHexString(new Random().nextInt(0x7fffffff));
        final BlockData data=Material.OAK_SIGN.createBlockData();
        final Sign sign=(Sign)data.createBlockState();
        for(int i=0;i<keys.size();i++)sign.getSide(Side.FRONT).line(i,Component.translatable(keys.get(i)));
        sign.getSide(Side.FRONT).line(3,Component.text(nonce));

        pending.put(p.getUniqueId(),new Pending(loc,nonce,keys));
        inst.debug("Sonde panneau pour "+p.getName()+" : "+keys);

        p.sendBlockChange(loc,data);
        p.sendBlockUpdate(loc,sign);
        p.openVirtualSign(Position.block(loc),Side.FRONT);
        //Fermer l'écran fait renvoyer le texte du panneau par le client
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
            if(p.isOnline())p.closeInventory();
        },1L);
        //Pas de réponse (client protégé) : on restaure le bloc et on passe à la suite
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
            final Pending still=pending.get(p.getUniqueId());
            if(still!=null&&still.nonce().equals(nonce)){
                pending.remove(p.getUniqueId());
                restore(p,loc);
                inst.debug("Sonde panneau : pas de réponse de "+p.getName()+" (client protégé ?)");
                next(p);
            }
        },100L);
    }

    @EventHandler
    public void onSign(UncheckedSignChangeEvent e){
        final Player p=e.getPlayer();
        final Pending probe=pending.get(p.getUniqueId());
        if(probe==null)return;
        final Position pos=e.getEditedBlockPosition();
        if(pos.blockX()!=probe.location().getBlockX()||pos.blockY()!=probe.location().getBlockY()||pos.blockZ()!=probe.location().getBlockZ())return;

        e.setCancelled(true);
        final List<Component> lines=e.lines();
        if(lines.size()<4||!PLAIN.serialize(lines.get(3)).equals(probe.nonce()))return;
        pending.remove(p.getUniqueId());

        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        final List<String> detected=new ArrayList<>();
        for(int i=0;i<probe.keys().size();i++){
            final String key=probe.keys().get(i);
            final String reply=PLAIN.serialize(lines.get(i)).trim();
            //Vanilla renvoie la clé brute (ou rien) ; un texte différent = le client connaît cette clé
            if(!reply.isEmpty()&&!reply.equals(key)){
                detected.add(inst.getSettings().signProbeKeys.get(key));
                inst.debug("Sonde panneau : "+p.getName()+" a répondu \""+reply+"\" pour "+key);
            }
        }

        ClientDetectorExtra.getServerImplementation().entity(p).run(()->{
            restore(p,probe.location());
            if(!detected.isEmpty()){
                final List<String> unique=new ArrayList<>(new LinkedHashSet<>(detected));
                ModChannelListener.addDetected(p,unique);
                inst.broadcastAdmins(inst.getPrefix()+inst.getRawMessage("alert-sign-probe")
                        .replace("%player%",p.getName()).replace("%mods%",String.join(", ",unique)));
                DetectorManager.checkMods(inst,p,unique);
            }
            next(p);
        });
    }

    private static void restore(@NotNull Player p,@NotNull Location loc){
        if(p.isOnline()&&p.getWorld().equals(loc.getWorld()))p.sendBlockChange(loc,loc.getBlock().getBlockData());
    }
}
