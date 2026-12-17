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
import santexfr.common.ProxyProtocol;
import santexfr.common.Sanitize;
import santexfr.events.PlayerModsDetectEvent;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Détecte les mods d'un joueur via les canaux de plugin messaging qu'il enregistre (paquet REGISTER). */
public class ModChannelListener implements Listener{
    private static final Map<UUID,Set<String>> mods=new ConcurrentHashMap<>();
    private static final Set<UUID> scheduled=ConcurrentHashMap.newKeySet();
    private static final Set<UUID> analyzed=ConcurrentHashMap.newKeySet();

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent e){
        if(!ClientDetectorExtra.getInstance().getSettings().modsEnabled)return;
        final String channel=e.getChannel();
        final String namespace=Sanitize.channelNamespace(channel);
        final Player p=e.getPlayer();
        ClientDetectorExtra.getInstance().debug("Canal enregistré par "+p.getName()+" : "+channel);
        if(namespace==null||ProxyProtocol.isInternalNamespace(namespace))return;
        mods.computeIfAbsent(p.getUniqueId(),k->ConcurrentHashMap.newKeySet()).add(namespace);

        //Premier canal de la session : on laisse le client finir d'enregistrer ses canaux, puis on analyse
        if(scheduled.add(p.getUniqueId())){
            ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
                if(p.isOnline())analyze(p);
            },60L);
        }
    }

    /**
     * Une fois les canaux connus : événement PlayerModsDetectEvent et alerte "nouveau mod", une seule fois par session.
     * Appelé après les enregistrements en jeu, et par DetectorManager pour les canaux déclarés en configuration.
     */
    public static void analyze(@NotNull Player p){
        if(!analyzed.add(p.getUniqueId()))return;
        final List<String> list=getMods(p);
        ClientDetectorExtra.getInstance().debug("Mods de "+p.getName()+" : "+list);
        if(!list.isEmpty())Bukkit.getPluginManager().callEvent(new PlayerModsDetectEvent(p,list));
        checkUnknownNamespaces(p);
    }

    /** Oublie les joueurs partis sans PlayerQuitEvent. */
    public static void sweep(@NotNull Set<UUID> online){
        mods.keySet().retainAll(online);
        scheduled.retainAll(online);
        analyzed.retainAll(online);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        mods.remove(e.getPlayer().getUniqueId());
        scheduled.remove(e.getPlayer().getUniqueId());
        analyzed.remove(e.getPlayer().getUniqueId());
    }

    /**
     * Les clients 1.20.2+ déclarent leurs canaux pendant la phase de configuration, et Paper ne déclenche alors pas
     * PlayerRegisterChannelEvent : on relit donc la liste des canaux que le serveur connaît pour ce joueur.
     */
    public static void syncListeningChannels(@NotNull Player p){
        if(!ClientDetectorExtra.getInstance().getSettings().modsEnabled)return;
        final Set<String> set=mods.computeIfAbsent(p.getUniqueId(),k->ConcurrentHashMap.newKeySet());
        for(final String channel:p.getListeningPluginChannels()){
            final String ns=Sanitize.channelNamespace(channel);
            if(ns!=null&&!ProxyProtocol.isInternalNamespace(ns)&&set.add(ns))ClientDetectorExtra.getInstance().debug("Canal connu pour "+p.getName()+" : "+channel);
        }
    }

    /** Canaux enregistrés (espaces de noms, hors "minecraft"), pour les règles "channels-*". */
    public static @NotNull Set<String> getNamespaces(@NotNull Player p){
        final Set<String> out=new HashSet<>();
        for(final String ns:mods.getOrDefault(p.getUniqueId(),Collections.emptySet()))
            if(!ProxyProtocol.isInternalNamespace(ns)&&!ClientDetectorExtra.getInstance().getSettings().modsIgnored.contains(ns))out.add(ns);
        return out;
    }

    //Espaces de noms déjà vus sur le serveur (fichier known-namespaces.txt)
    private static final Set<String> knownNamespaces=ConcurrentHashMap.newKeySet();
    private static volatile boolean namespacesLoaded;
    private static volatile boolean learningNamespaces;

    private static synchronized void loadNamespaces(){
        if(namespacesLoaded)return;
        namespacesLoaded=true;
        final File file=new File(ClientDetectorExtra.getInstance().getDataFolder(),"known-namespaces.txt");
        learningNamespaces=!file.exists();
        if(learningNamespaces)return;
        try{
            for(final String line:Files.readAllLines(file.toPath(),StandardCharsets.UTF_8))
                if(!line.isBlank())knownNamespaces.add(line.trim().toLowerCase());
        }catch(IOException e){
            ClientDetectorExtra.getInstance().getLogger().warning("Lecture de known-namespaces.txt impossible : "+e.getMessage());
        }
    }

    /** Prévient le staff quand un client enregistre un canal jamais vu sur le serveur (souvent un nouveau mod). */
    private static void checkUnknownNamespaces(@NotNull Player p){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        if(!inst.getSettings().alertUnknownNamespaces)return;
        loadNamespaces();
        final List<String> fresh=new ArrayList<>();
        for(final String ns:getMods(p))if(knownNamespaces.add(ns))fresh.add(ns);
        if(fresh.isEmpty())return;
        ClientDetectorExtra.getServerImplementation().async().runNow(()->{
            try{
                final File file=new File(inst.getDataFolder(),"known-namespaces.txt");
                final List<String> all=new ArrayList<>(knownNamespaces);
                Collections.sort(all);
                Files.write(file.toPath(),all,StandardCharsets.UTF_8);
            }catch(IOException e){
                inst.getLogger().warning("Écriture de known-namespaces.txt impossible : "+e.getMessage());
            }
        });
        //Premier démarrage : on apprend sans alerter
        if(learningNamespaces)return;
        final List<String> names=new ArrayList<>();
        for(final String ns:fresh)names.add(displayName(ns));
        inst.broadcastAdmins(inst.getPrefix()+inst.getRawMessage("alert-unknown-namespace")
                .replace("%player%",p.getName()).replace("%mods%",String.join(", ",names)));
    }

    /** "Nom lisible (namespace)" pour un mod légitime connu, sinon le namespace tel quel. */
    public static @NotNull String displayName(@NotNull String namespace){
        final String name=ClientDetectorExtra.getInstance().getSettings().knownMods.get(namespace.toLowerCase());
        return name==null?namespace:name+" ("+namespace+")";
    }

    /** Mods du joueur avec leur nom lisible quand il est connu. */
    public static @NotNull List<String> getModsDisplay(@NotNull Player p){
        final List<String> list=new ArrayList<>();
        for(final String m:getMods(p))list.add(displayName(m));
        return list;
    }

    /** Ajoute des mods détectés autrement (sonde par panneau) à la liste du joueur. */
    public static void addDetected(@NotNull Player p,@NotNull List<String> detected){
        final Set<String> set=mods.computeIfAbsent(p.getUniqueId(),k->ConcurrentHashMap.newKeySet());
        for(final String m:detected)set.add(m.toLowerCase());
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
