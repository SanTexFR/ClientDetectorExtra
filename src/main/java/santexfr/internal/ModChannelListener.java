package santexfr.internal;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.events.PlayerModsDetectEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Détecte les mods d'un joueur via les canaux de plugin messaging qu'il enregistre (paquet REGISTER). */
public class ModChannelListener implements Listener{
    private static final Map<UUID,Set<String>> mods=new ConcurrentHashMap<>();
    private static final Set<UUID> scheduled=ConcurrentHashMap.newKeySet();

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent e){
        if(!ClientDetectorExtra.getInstance().getSettings().modsEnabled)return;
        final String channel=e.getChannel();
        final int idx=channel.indexOf(':');
        final String namespace=(idx>0?channel.substring(0,idx):channel).toLowerCase();
        final Player p=e.getPlayer();
        ClientDetectorExtra.getInstance().debug("Canal enregistré par "+p.getName()+" : "+channel);
        mods.computeIfAbsent(p.getUniqueId(),k->ConcurrentHashMap.newKeySet()).add(namespace);

        //Premier canal de la session : on laisse le client finir d'enregistrer ses canaux, puis on analyse
        if(scheduled.add(p.getUniqueId())){
            ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
                if(!p.isOnline())return;
                final List<String> list=getMods(p);
                ClientDetectorExtra.getInstance().debug("Mods de "+p.getName()+" : "+list);
                Bukkit.getPluginManager().callEvent(new PlayerModsDetectEvent(p,list));
                DetectorManager.checkMods(ClientDetectorExtra.getInstance(),p,list);
            },60L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        mods.remove(e.getPlayer().getUniqueId());
        scheduled.remove(e.getPlayer().getUniqueId());
    }

    /** Espaces de noms détectés, hors ceux ignorés dans la config, triés. */
    public static @NotNull List<String> getMods(@NotNull Player p){
        final Set<String> ignored=ClientDetectorExtra.getInstance().getSettings().modsIgnored;
        final List<String> list=new ArrayList<>();
        for(final String m:mods.getOrDefault(p.getUniqueId(),Collections.emptySet()))
            if(!ignored.contains(m))list.add(m);
        Collections.sort(list);
        return list;
    }
}
