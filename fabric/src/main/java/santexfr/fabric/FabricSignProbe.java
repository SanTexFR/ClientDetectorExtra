package santexfr.fabric;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.common.Settings;
import santexfr.common.Signatures;
import santexfr.fabric.compat.SignCompat;
import santexfr.common.VerdictStore;
import santexfr.common.rules.Rule;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sonde par panneau sur Fabric : on envoie au client un panneau qui n'existe pas côté serveur, contenant une clé
 * de contrôle (key.jump) et des clés de traduction de mods, on ouvre puis ferme l'éditeur. Le client renvoie le
 * texte affiché : une clé traduite = mod installé ; clé de contrôle non traduite = client protégé.
 */
public final class FabricSignProbe{
    private static final int KEYS_PER_SIGN=2;
    private static final String CANARY="key.jump";
    private static final String KEYBIND_PREFIX="keybind:";

    /** Panneau en attente de réponse ; le monde sert à ne pas « restaurer » un bloc d'un autre monde. */
    private record Pending(@NotNull BlockPos pos,@NotNull ServerLevel level,@NotNull String nonce,@NotNull List<String> keys){}

    private static final class Run{
        final Deque<List<String>> queue=new ArrayDeque<>();
        final Set<String> detected=new LinkedHashSet<>();
        final @Nullable CommandSourceStack requester;
        final boolean secondPass;
        boolean protectedClient;

        Run(@Nullable CommandSourceStack requester,boolean secondPass){
            this.requester=requester;
            this.secondPass=secondPass;
        }
    }

    private static final Map<UUID,Pending> pending=new ConcurrentHashMap<>();
    private static final Map<UUID,Run> runs=new ConcurrentHashMap<>();
    private static final Map<UUID,Long> lastProbe=new ConcurrentHashMap<>();
    private static final Map<UUID,Object> sessions=new ConcurrentHashMap<>();
    private static final Set<UUID> secondPassPending=ConcurrentHashMap.newKeySet();

    private FabricSignProbe(){}

    /** À la connexion : première sonde, puis re-vérifications si configurées. */
    static void onJoin(@NotNull ServerPlayer p){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final Settings st=plugin.settings();
        if(!st.signProbeEnabled||Signatures.probeKeys(st).isEmpty())return;
        if(FabricPermissions.has(p,"clientdetector.bypass.probe",false))return;
        final UUID id=p.getUUID();
        plugin.runLater(()->{
            final ServerPlayer still=FabricDetector.player(id);
            if(still!=null)start(still,null,false);
        },Math.max(1,st.signProbeDelaySeconds)*1000L);
        //Jeton de session : une boucle de re-vérification d'une connexion précédente s'arrête d'elle-même
        final Object session=new Object();
        sessions.put(id,session);
        if(st.signProbeRecheckMinutes>0)scheduleRecheck(id,session,st.signProbeRecheckMinutes*60_000L);
    }

    private static void scheduleRecheck(@NotNull UUID id,@NotNull Object session,long periodMs){
        ClientDetectorFabric.get().runLater(()->{
            final ServerPlayer p=FabricDetector.player(id);
            if(p==null||sessions.get(id)!=session)return;
            if(ClientDetectorFabric.get().settings().signProbeEnabled)start(p,null,false);
            scheduleRecheck(id,session,periodMs);
        },periodMs);
    }

    static void sweep(@NotNull Set<UUID> online){
        sessions.keySet().retainAll(online);
        secondPassPending.retainAll(online);
        pending.keySet().retainAll(online);
        runs.keySet().retainAll(online);
        lastProbe.keySet().retainAll(online);
    }

    static void onQuit(@NotNull UUID id){
        sessions.remove(id);
        secondPassPending.remove(id);
        pending.remove(id);
        runs.remove(id);
        lastProbe.remove(id);
    }

    /** Une sonde (ou sa 2e passe) est en cours pour ce joueur. */
    static boolean isRunning(@NotNull UUID player){
        return runs.containsKey(player)||secondPassPending.contains(player);
    }

    /** Lance une sonde complète (sur le thread du serveur). */
    static void start(@NotNull ServerPlayer p,@Nullable CommandSourceStack requester,boolean secondPass){
        if(runs.containsKey(p.getUUID())||(!secondPass&&secondPassPending.contains(p.getUUID())))return;
        final List<String> keys=new ArrayList<>(Signatures.probeKeys(ClientDetectorFabric.get().settings()).keySet());
        if(keys.isEmpty())return;
        final Run run=new Run(requester,secondPass);
        for(int i=0;i<keys.size();i+=KEYS_PER_SIGN)run.queue.add(keys.subList(i,Math.min(i+KEYS_PER_SIGN,keys.size())));
        runs.put(p.getUUID(),run);
        lastProbe.put(p.getUUID(),System.currentTimeMillis());
        next(p);
    }

    private static void next(@NotNull ServerPlayer p){
        final Run run=runs.get(p.getUUID());
        if(run==null)return;
        if(run.queue.isEmpty()){
            finish(p,run);
            return;
        }
        final List<String> keys=run.queue.poll();
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final ServerLevel level=p.level();

        //Panneau invisible quelques blocs sous le joueur (dans les limites du monde)
        BlockPos pos=p.blockPosition().below(5);
        if(pos.getY()<level.getMinY())pos=new BlockPos(pos.getX(),level.getMinY(),pos.getZ());

        final String nonce=Integer.toHexString(new Random().nextInt(0x7fffffff));
        final List<Component> lines=new ArrayList<>();
        lines.add(Component.translatable(CANARY));
        for(final String key:keys)lines.add(component(key));
        while(lines.size()<3)lines.add(Component.empty());
        lines.add(Component.literal(nonce));

        pending.put(p.getUUID(),new Pending(pos,level,nonce,keys));
        plugin.debug("Sonde panneau pour "+p.getPlainTextName()+" : "+keys);
        SignCompat.openFakeSign(p,pos,lines);
        //Fermer l'écran fait renvoyer le texte du panneau par le client
        final UUID id=p.getUUID();
        final BlockPos signPos=pos;
        plugin.runLater(()->{
            final ServerPlayer still=FabricDetector.player(id);
            if(still!=null)still.connection.send(new ClientboundContainerClosePacket(0));
        },50L);
        //Pas de réponse : client qui bloque la technique
        plugin.runLater(()->{
            final Pending still=pending.get(id);
            //Retrait atomique : si la réponse du client arrive au même moment, un seul des deux la traite
            if(still==null||!still.nonce().equals(nonce)||!pending.remove(id,still))return;
            run.protectedClient=true;
            final ServerPlayer target=FabricDetector.player(id);
            if(target==null)return;
            restore(target,signPos,level);
            plugin.debug("Sonde panneau : pas de réponse de "+target.getPlainTextName());
            next(target);
        },5000L);
    }

    private static @NotNull Component component(@NotNull String key){
        return key.startsWith(KEYBIND_PREFIX)?Component.keybind(key.substring(KEYBIND_PREFIX.length())):Component.translatable(key);
    }

    private static @NotNull String rawKey(@NotNull String key){
        return key.startsWith(KEYBIND_PREFIX)?key.substring(KEYBIND_PREFIX.length()):key;
    }

    /**
     * Appelé par le mixin (thread réseau) quand le client renvoie un panneau.
     * @return true si c'était notre sonde (le paquet est alors ignoré par le serveur)
     */
    public static boolean onSignUpdate(@NotNull ServerPlayer p,@NotNull BlockPos pos,@NotNull List<String> lines){
        final Pending probe=pending.get(p.getUUID());
        if(probe==null||!probe.pos().equals(pos))return false;
        if(lines.size()<4||!lines.get(3).trim().equals(probe.nonce()))return true;
        //Retrait atomique : le délai d'attente a peut-être déjà traité ce panneau
        if(!pending.remove(p.getUUID(),probe))return true;
        final Run run=runs.get(p.getUUID());
        if(run==null)return true;

        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final String canary=lines.get(0).trim();
        if(canary.isEmpty()||canary.equals(CANARY)){
            run.protectedClient=true;
            plugin.debug("Sonde panneau : "+p.getPlainTextName()+" n'a pas traduit la clé de contrôle (client protégé)");
        }else{
            for(int i=0;i<probe.keys().size();i++){
                final String key=probe.keys().get(i);
                final String reply=lines.get(i+1).trim();
                if(!reply.isEmpty()&&!reply.equals(rawKey(key))){
                    run.detected.add(Signatures.probeKeys(plugin.settings()).getOrDefault(key,rawKey(key)));
                    plugin.debug("Sonde panneau : "+p.getPlainTextName()+" a répondu \""+reply+"\" pour "+key);
                }
            }
        }
        final UUID id=p.getUUID();
        plugin.runSync(()->{
            final ServerPlayer target=FabricDetector.player(id);
            if(target==null)return;
            restore(target,probe.pos(),probe.level());
            next(target);
        });
        return true;
    }

    private static void finish(@NotNull ServerPlayer p,@NotNull Run run){
        runs.remove(p.getUUID());
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final FabricMessages m=plugin.messages();
        if(!run.detected.isEmpty()){
            final List<String> mods=new ArrayList<>(run.detected);
            FabricDetector.addDetected(p.getUUID(),mods);
            FabricDetector.broadcast(m.get("alert-sign-probe",true,"%player%",p.getPlainTextName(),"%mods%",String.join(", ",mods)));
            FabricDetector.onProbeResult(p,Rule.Probe.DETECTED);
            if(run.requester!=null)run.requester.sendSystemMessage(m.get("probe-result-detected",true,"%player%",p.getPlainTextName(),"%mods%",String.join(", ",mods)));
            return;
        }
        if(run.protectedClient){
            if(!run.secondPass&&plugin.settings().signProbeDoubleCheck){
                final UUID id=p.getUUID();
                secondPassPending.add(id);
                plugin.runLater(()->{
                    secondPassPending.remove(id);
                    final ServerPlayer still=FabricDetector.player(id);
                    if(still!=null)start(still,run.requester,true);
                },2000L);
                return;
            }
            VerdictStore.flag(p.getUUID(),VerdictStore.Level.PROTECTED,"sign probe blocked");
            FabricDetector.broadcast(m.get("alert-probe-protected",true,"%player%",p.getPlainTextName()));
            FabricDetector.onProbeResult(p,Rule.Probe.PROTECTED);
            if(run.requester!=null)run.requester.sendSystemMessage(m.get("probe-result-protected",true,"%player%",p.getPlainTextName()));
            return;
        }
        FabricDetector.onProbeResult(p,Rule.Probe.CLEAN);
        if(run.requester!=null)run.requester.sendSystemMessage(m.get("probe-result-clean",true,"%player%",p.getPlainTextName()));
    }

    /** Remet le vrai bloc côté client, seulement s'il est toujours dans le monde du panneau. */
    private static void restore(@NotNull ServerPlayer p,@NotNull BlockPos pos,@NotNull ServerLevel level){
        //Changement de dimension : le client a déjà oublié le faux panneau, et ce bloc-là appartient à un autre monde
        if(p.level()!=level)return;
        p.connection.send(new ClientboundBlockUpdatePacket(level,pos));
    }
}
