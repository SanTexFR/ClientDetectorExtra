package santexfr.internal;

import santexfr.common.VerdictStore;
import com.cjcrafter.foliascheduler.TaskImplementation;
import io.papermc.paper.event.packet.UncheckedSignChangeEvent;
import io.papermc.paper.math.Position;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.ClientDetectorExtra;
import santexfr.common.Signatures;
import santexfr.DetectorManager;
import santexfr.common.Settings;
import santexfr.common.rules.Rule;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sonde par panneau (expérimental) : le serveur envoie un panneau invisible contenant des clés de traduction
 * de mods, ouvre puis ferme aussitôt l'éditeur. Un client vanilla renvoie la clé telle quelle, un client
 * qui a le mod renvoie le texte traduit (ou la touche associée) : le mod est alors détecté.
 * <p>
 * Chaque panneau contient une clé de contrôle vanilla (key.jump) : si elle n'est pas traduite, le client
 * bloque la technique et le joueur est marqué PROTÉGÉ au lieu de CLEAN. Une seconde vérification est faite
 * avant de conclure. Nécessite Paper 1.21.4+ (UncheckedSignChangeEvent) : n'est enregistré que si l'API existe.
 */
public final class SignProbe implements Listener{
    private static final int KEYS_PER_SIGN=2;
    private static final String CANARY="key.jump";
    private static final String KEYBIND_PREFIX="keybind:";
    private static final PlainTextComponentSerializer PLAIN=PlainTextComponentSerializer.plainText();

    private static SignProbe instance;

    /** Panneau en attente de réponse. */
    private record Pending(@NotNull Location location,@NotNull String nonce,@NotNull List<String> keys){}

    /** Une sonde complète (plusieurs panneaux) pour un joueur. */
    private static final class Run{
        final Deque<List<String>> queue=new ArrayDeque<>();
        final Set<String> detected=new LinkedHashSet<>();
        final @Nullable UUID requester;
        final boolean secondPass;
        boolean protectedClient;

        Run(@Nullable UUID requester,boolean secondPass){
            this.requester=requester;
            this.secondPass=secondPass;
        }
    }

    private final Map<UUID,Pending> pending=new ConcurrentHashMap<>();
    private final Map<UUID,Run> runs=new ConcurrentHashMap<>();
    private final Map<UUID,Long> lastProbe=new ConcurrentHashMap<>();
    private final Set<UUID> secondPassPending=ConcurrentHashMap.newKeySet();
    private final Map<UUID,TaskImplementation<?>> recheckTasks=new ConcurrentHashMap<>();

    public SignProbe(){
        instance=this;
    }

    /** Instance active, ou null si le serveur ne supporte pas la sonde. */
    public static @Nullable SignProbe get(){
        return instance;
    }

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
        if(!st.signProbeEnabled||Signatures.probeKeys(st).isEmpty())return;
        final Player p=e.getPlayer();
        if(ClientDetectorExtra.getInstance().bypasses(p,"clientdetector.bypass.probe"))return;
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->start(p,null,false),Math.max(20L,st.signProbeDelaySeconds*20L));

        //Re-vérification régulière : certains joueurs injectent leur cheat après la connexion
        if(st.signProbeRecheckMinutes>0){
            final long period=st.signProbeRecheckMinutes*1200L;
            recheckTasks.put(p.getUniqueId(),ClientDetectorExtra.getServerImplementation().entity(p).runAtFixedRate(()->{
                if(p.isOnline()&&ClientDetectorExtra.getInstance().getSettings().signProbeEnabled)start(p,null,false);
            },period,period));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        final UUID id=e.getPlayer().getUniqueId();
        pending.remove(id);
        runs.remove(id);
        lastProbe.remove(id);
        final TaskImplementation<?> task=recheckTasks.remove(id);
        if(task!=null)task.cancel();
    }

    /** Une sonde (ou sa 2e passe) est en cours pour ce joueur. */
    public boolean isRunning(@NotNull UUID player){
        return runs.containsKey(player)||secondPassPending.contains(player);
    }

    /**
     * Lance une sonde complète.
     * @param requester joueur ou console à qui envoyer le résultat (null = alertes habituelles uniquement)
     */
    public void start(@NotNull Player p,@Nullable CommandSender requester,boolean secondPass){
        if(!p.isOnline()||runs.containsKey(p.getUniqueId())||(!secondPass&&secondPassPending.contains(p.getUniqueId())))return;
        final List<String> keys=new ArrayList<>(Signatures.probeKeys(ClientDetectorExtra.getInstance().getSettings()).keySet());
        if(keys.isEmpty())return;
        final UUID requesterId=requester instanceof Player rp?rp.getUniqueId():(requester==null?null:new UUID(0,0));
        final Run run=new Run(requesterId,secondPass);
        for(int i=0;i<keys.size();i+=KEYS_PER_SIGN)run.queue.add(keys.subList(i,Math.min(i+KEYS_PER_SIGN,keys.size())));
        runs.put(p.getUniqueId(),run);
        lastProbe.put(p.getUniqueId(),System.currentTimeMillis());
        next(p);
    }

    private void next(@NotNull Player p){
        final Run run=runs.get(p.getUniqueId());
        if(run==null)return;
        if(run.queue.isEmpty()||!p.isOnline()){
            finish(p,run);
            return;
        }
        final List<String> keys=run.queue.poll();
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();

        //Panneau invisible quelques blocs sous le joueur (dans les limites du monde)
        final Location loc=p.getLocation().getBlock().getLocation();
        loc.setY(Math.max(p.getWorld().getMinHeight(),Math.min(p.getWorld().getMaxHeight()-1,loc.getBlockY()-5)));

        final String nonce=Integer.toHexString(new Random().nextInt(0x7fffffff));
        final BlockData data=Material.OAK_SIGN.createBlockData();
        final Sign sign=(Sign)data.createBlockState();
        sign.getSide(Side.FRONT).line(0,Component.translatable(CANARY));
        for(int i=0;i<keys.size();i++)sign.getSide(Side.FRONT).line(i+1,component(keys.get(i)));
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
        //Pas de réponse : client qui bloque la technique
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
            final Pending still=pending.get(p.getUniqueId());
            if(still!=null&&still.nonce().equals(nonce)){
                pending.remove(p.getUniqueId());
                restore(p,loc);
                run.protectedClient=true;
                inst.debug("Sonde panneau : pas de réponse de "+p.getName());
                next(p);
            }
        },100L);
    }

    private static @NotNull Component component(@NotNull String key){
        return key.startsWith(KEYBIND_PREFIX)?Component.keybind(key.substring(KEYBIND_PREFIX.length())):Component.translatable(key);
    }

    private static @NotNull String rawKey(@NotNull String key){
        return key.startsWith(KEYBIND_PREFIX)?key.substring(KEYBIND_PREFIX.length()):key;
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
        final Run run=runs.get(p.getUniqueId());
        if(run==null)return;

        //Clé de contrôle non traduite : le client renvoie tout tel quel, la sonde ne peut rien conclure
        final String canary=PLAIN.serialize(lines.get(0)).trim();
        if(canary.isEmpty()||canary.equals(CANARY)){
            run.protectedClient=true;
            inst.debug("Sonde panneau : "+p.getName()+" n'a pas traduit la clé de contrôle (client protégé)");
        }else{
            for(int i=0;i<probe.keys().size();i++){
                final String key=probe.keys().get(i);
                final String reply=PLAIN.serialize(lines.get(i+1)).trim();
                //Vanilla renvoie la clé brute (ou rien) ; un texte différent = le client connaît cette clé
                if(!reply.isEmpty()&&!reply.equals(rawKey(key))){
                    run.detected.add(Signatures.probeKeys(inst.getSettings()).getOrDefault(key,rawKey(key)));
                    inst.debug("Sonde panneau : "+p.getName()+" a répondu \""+reply+"\" pour "+key);
                }
            }
        }

        ClientDetectorExtra.getServerImplementation().entity(p).run(()->{
            restore(p,probe.location());
            next(p);
        });
    }

    /** Fin de la sonde : verdict, alertes, et seconde vérification si le client semble protégé. */
    private void finish(@NotNull Player p,@NotNull Run run){
        runs.remove(p.getUniqueId());
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        final CommandSender requester=requester(run);
        if(!p.isOnline())return;

        if(!run.detected.isEmpty()){
            final List<String> mods=new ArrayList<>(run.detected);
            ModChannelListener.addDetected(p,mods);
            inst.broadcastAdmins(inst.getPrefix()+inst.getRawMessage("alert-sign-probe")
                    .replace("%player%",p.getName()).replace("%mods%",String.join(", ",mods)));
            DetectorManager.onProbeResult(inst,p,Rule.Probe.DETECTED);
            if(requester!=null)requester.sendMessage(inst.getMessage("probe-result-detected")
                    .replace("%player%",p.getName()).replace("%mods%",String.join(", ",mods)));
            return;
        }

        if(run.protectedClient){
            if(!run.secondPass&&inst.getSettings().signProbeDoubleCheck){
                inst.debug("Sonde panneau : seconde vérification pour "+p.getName());
                //Réserve la place : une re-vérification ou un déclenchement anticheat ne doit pas passer devant
                secondPassPending.add(p.getUniqueId());
                ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(()->{
                    secondPassPending.remove(p.getUniqueId());
                    start(p,requester,true);
                },40L);
                return;
            }
            Verdicts.flag(p,VerdictStore.Level.PROTECTED,"sign probe blocked");
            DetectorManager.onProbeResult(inst,p,Rule.Probe.PROTECTED);
            inst.broadcastAdmins(inst.getPrefix()+inst.getRawMessage("alert-probe-protected").replace("%player%",p.getName()));
            if(requester!=null)requester.sendMessage(inst.getMessage("probe-result-protected").replace("%player%",p.getName()));
            return;
        }

        DetectorManager.onProbeResult(inst,p,Rule.Probe.CLEAN);
        if(requester!=null)requester.sendMessage(inst.getMessage("probe-result-clean").replace("%player%",p.getName()));
    }

    private static @Nullable CommandSender requester(@NotNull Run run){
        if(run.requester==null)return null;
        if(run.requester.getMostSignificantBits()==0&&run.requester.getLeastSignificantBits()==0)return Bukkit.getConsoleSender();
        return Bukkit.getPlayer(run.requester);
    }

    private static void restore(@NotNull Player p,@NotNull Location loc){
        if(p.isOnline()&&p.getWorld().equals(loc.getWorld()))p.sendBlockChange(loc,loc.getBlock().getBlockData());
    }

    /**
     * Lance une sonde quand un anticheat (Grim, Vulcan...) signale un joueur. Les événements sont trouvés par
     * réflexion (pas de dépendance) : les classes absentes sont simplement ignorées.
     */
    public void registerAnticheatHooks(@NotNull ClientDetectorExtra plugin){
        final Settings st=plugin.getSettings();
        if(!st.probeOnAnticheatFlag)return;
        for(final String className:st.anticheatEvents){
            try{
                final Class<?> raw=Class.forName(className);
                if(!Event.class.isAssignableFrom(raw))continue;
                @SuppressWarnings("unchecked") final Class<? extends Event> type=(Class<? extends Event>)raw;
                Bukkit.getPluginManager().registerEvent(type,this,EventPriority.MONITOR,(listener,event)->{
                    if(type.isInstance(event))onAnticheatFlag(event);
                },plugin,true);
                plugin.getLogger().info("Sonde déclenchée par l'anticheat : "+className);
            }catch(ClassNotFoundException ignored){
            }catch(Throwable t){
                plugin.getLogger().warning("Impossible d'écouter "+className+" : "+t.getMessage());
            }
        }
    }

    private void onAnticheatFlag(@NotNull Event event){
        final Player p=playerOf(event);
        if(p==null||ClientDetectorExtra.getInstance().bypasses(p,"clientdetector.bypass.probe"))return;
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        if(!inst.getSettings().signProbeEnabled)return;
        final long cooldown=inst.getSettings().anticheatCooldownMinutes*60_000L;
        final Long last=lastProbe.get(p.getUniqueId());
        if(last!=null&&System.currentTimeMillis()-last<cooldown)return;
        lastProbe.put(p.getUniqueId(),System.currentTimeMillis());
        inst.debug("Anticheat : "+p.getName()+" signalé par "+event.getEventName()+", sonde lancée");
        ClientDetectorExtra.getServerImplementation().entity(p).run(()->start(p,null,false));
    }

    /** Récupère le joueur d'un événement d'anticheat (getPlayer() renvoie un Player ou un objet avec getUniqueId()). */
    private static @Nullable Player playerOf(@NotNull Event event){
        try{
            final Method m=event.getClass().getMethod("getPlayer");
            final Object o=m.invoke(event);
            if(o instanceof Player pl)return pl;
            if(o!=null){
                final Object id=o.getClass().getMethod("getUniqueId").invoke(o);
                if(id instanceof UUID uuid)return Bukkit.getPlayer(uuid);
            }
        }catch(Throwable ignored){}
        return null;
    }
}
