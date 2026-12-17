package santexfr.fabric;

import net.fabricmc.fabric.api.networking.v1.ClientboundConfigurationChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ClientboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import org.jetbrains.annotations.NotNull;
import santexfr.common.*;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Détection côté serveur Fabric : brand (mixin), canaux (API Fabric), règles, sanctions et alertes. */
public final class FabricDetector{
    /** Délai avant d'évaluer les règles qui ont besoin des canaux. */
    private static final long MODS_DELAY_MS=4000L;

    private static final Map<UUID,String> brands=new ConcurrentHashMap<>();
    private static final Map<UUID,Set<String>> namespaces=new ConcurrentHashMap<>();
    private static final Set<UUID> online=ConcurrentHashMap.newKeySet();
    /** Mods détectés par la sonde par panneau. */
    private static final Map<UUID,Set<String>> probeMods=new ConcurrentHashMap<>();
    private static final Map<UUID,Rule.Probe> probeResults=new ConcurrentHashMap<>();

    private FabricDetector(){}

    static void register(@NotNull ClientDetectorFabric plugin){
        ClientboundConfigurationChannelEvents.REGISTER.register((handler,sender,server,channels)->
                addChannels(new NameAndId(handler.getOwner()).id(),channels));
        ClientboundPlayChannelEvents.REGISTER.register((handler,sender,server,channels)->
                addChannels(handler.getPlayer().getUUID(),channels));
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server)->onJoin(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->onQuit(handler.getPlayer().getUUID()));
    }

    //ÉVÉNEMENTS

    /** Appelé par le mixin à chaque paquet minecraft:brand (configuration ou jeu). */
    public static void onBrand(@NotNull UUID id,@NotNull String name,@NotNull String rawBrand){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final String brand=Sanitize.brand(rawBrand);
        final String previous=brands.put(id,brand);
        plugin.debug("Brand reçu de "+name+" : \""+brand+"\"");
        if(previous!=null&&!previous.equals(brand)&&online.contains(id)){
            plugin.runSync(()->{
                final ServerPlayer p=player(id);
                if(p==null)return;
                broadcast(plugin.messages().get("alert-ingame-change",true,"%player%",name,"%old%",previous,"%new%",brand));
                if(plugin.config().getBoolean("webhooks.alert-client-change",true))webhook("change",p,Map.of("old",previous,"new",brand));
            });
        }
    }

    private static void addChannels(@NotNull UUID id,@NotNull List<Identifier> channels){
        final Set<String> set=namespaces.computeIfAbsent(id,k->ConcurrentHashMap.newKeySet());
        for(final Identifier channel:channels){
            ClientDetectorFabric.get().debug("Canal enregistré par "+id+" : "+channel);
            final String ns=channel.getNamespace().toLowerCase(Locale.ROOT);
            if(!ProxyProtocol.isInternalNamespace(ns))set.add(ns);
        }
    }

    private static void onJoin(@NotNull ServerPlayer p){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final UUID id=p.getUUID();
        online.add(id);
        plugin.runLater(()->{
            final ServerPlayer still=player(id);
            if(still!=null)plugin.notifyUpdate(still);
        },2000L);
        final String brand=brand(p);
        broadcast(plugin.messages().get("player-info",true,"%player%",p.getPlainTextName(),"%brand%",brand,
                "%is_bedrock%",plugin.messages().plain(isBedrock(p)?"bool-yes":"bool-no")),false);
        evaluate(p,RuleEngine.Phase.JOIN);
        recordJoin(p,brand);
        FabricSignProbe.onJoin(p);
        plugin.runLater(()->{
            final ServerPlayer still=player(id);
            if(still==null)return;
            final List<RuleEngine.Match> found=evaluate(still,RuleEngine.Phase.MODS);
            maybeProbe(still,found);
            if(plugin.settings().alertUnknownNamespaces){
                final List<String> fresh=KnownNamespaces.register(namespaces.getOrDefault(id,Set.of()));
                if(!fresh.isEmpty())broadcast(plugin.messages().get("alert-unknown-namespace",true,"%player%",still.getPlainTextName(),"%mods%",String.join(", ",fresh)));
            }
            joinWebhook(still,brand(still));
        },MODS_DELAY_MS);
    }

    /**
     * Sonde automatique quand les canaux rendent le joueur douteux : brand vanilla avec des canaux,
     * ou règle de canaux qui le rend suspect. Sans effet si la sonde tourne déjà à chaque connexion.
     */
    private static void maybeProbe(@NotNull ServerPlayer p,@NotNull List<RuleEngine.Match> found){
        final Settings st=ClientDetectorFabric.get().settings();
        if(!st.probeOnSuspiciousChannels||st.signProbeEnabled||Signatures.probeKeys(st).isEmpty())return;
        if(bypasses(p,"clientdetector.bypass.probe")||FabricSignProbe.isRunning(p.getUUID()))return;
        if(!RuleEngine.suspiciousChannels(context(p),found))return;
        ClientDetectorFabric.get().debug("Sonde automatique pour "+p.getPlainTextName()+" (canaux suspects)");
        FabricSignProbe.start(p,null,false);
    }

    /** Permission bypass, ou admin quand blacklist.admins-bypass est activé. */
    static boolean bypasses(@NotNull ServerPlayer p,@NotNull String bypassPermission){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        return FabricPermissions.has(p,bypassPermission,false)
                ||(plugin.settings().adminsBypass&&FabricPermissions.has(p,plugin.adminPermission(),true));
    }

    /** Oublie les joueurs partis sans déconnexion vue (ex : pendant la configuration). */
    static void sweep(@NotNull Set<UUID> keep){
        online.retainAll(keep);
        brands.keySet().retainAll(keep);
        namespaces.keySet().retainAll(keep);
        probeMods.keySet().retainAll(keep);
        probeResults.keySet().retainAll(keep);
        FabricSignProbe.sweep(keep);
    }

    private static void onQuit(@NotNull UUID id){
        online.remove(id);
        brands.remove(id);
        namespaces.remove(id);
        VerdictStore.clear(id);
        Punisher.clear(id);
        RuleEngine.clear(id);
        probeMods.remove(id);
        probeResults.remove(id);
        FabricSignProbe.onQuit(id);
    }

    /** Mods détectés par la sonde, ajoutés à la liste du joueur. */
    static void addDetected(@NotNull UUID id,@NotNull List<String> mods){
        probeMods.computeIfAbsent(id,k->ConcurrentHashMap.newKeySet()).addAll(mods);
    }

    /** Résultat de la sonde : enregistré pour les règles "probe:", puis réévaluation. */
    static void onProbeResult(@NotNull ServerPlayer p,@NotNull Rule.Probe result){
        probeResults.put(p.getUUID(),result);
        evaluate(p,RuleEngine.Phase.PROBE);
    }

    /** Canaux pris en compte par les règles : sans ceux ignorés dans la config (mods.ignored). */
    private static @NotNull Set<String> ruleNamespaces(@NotNull UUID id){
        final Set<String> out=new HashSet<>(namespaces.getOrDefault(id,Set.of()));
        out.removeAll(ClientDetectorFabric.get().settings().modsIgnored);
        return out;
    }

    //RÈGLES

    public static @NotNull RuleContext context(@NotNull ServerPlayer p){
        return new RuleContext(brand(p),isBedrock(p),ruleNamespaces(p.getUUID()),mods(p),probeResults.get(p.getUUID()));
    }

    static List<RuleEngine.Match> evaluate(@NotNull ServerPlayer p,@NotNull RuleEngine.Phase phase){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        if(bypasses(p,"clientdetector.bypass.blacklist"))return List.of();
        final Settings st=plugin.settings();
        final List<RuleEngine.Match> matches=RuleEngine.evaluate(p.getUUID(),st.rules,context(p),phase);
        Detections.apply(p.getUUID(),p.getPlainTextName(),matches,new Detections.Sink(){
            @Override
            public void flag(@NotNull VerdictStore.Level level,@NotNull String reason){
                VerdictStore.flag(p.getUUID(),level,reason);
            }

            @Override
            public void punish(@NotNull String detail,@NotNull String template){
                FabricDetector.punish(p,detail,template);
            }

            @Override
            public void alert(@NotNull String template,@NotNull String detail){
                broadcast(plugin.messages().format(plugin.messages().raw("prefix")+template,"%player%",p.getPlainTextName(),"%brand%",detail));
            }

            @Override
            public @NotNull String raw(@NotNull String key){
                return plugin.messages().raw(key);
            }
        });
        return matches;
    }

    //SANCTIONS

    private static void punish(@NotNull ServerPlayer p,@NotNull String detail,@NotNull String alertTemplate){
        Punisher.punish(HOST,target(p.getUUID(),p.getPlainTextName()),detail,alertTemplate);
    }

    /** Ce que le serveur Fabric fournit aux sanctions communes. */
    private static final Punisher.Host HOST=new Punisher.Host(){
        @Override
        public void notifyStaff(@NotNull String rawTemplate,@NotNull String... placeholders){
            ClientDetectorFabric.get().runSync(()->broadcast(ClientDetectorFabric.get().messages().format(rawTemplate,placeholders)));
        }

        @Override
        public void runCommand(@NotNull String command){
            ClientDetectorFabric.get().runSync(()->FabricDetector.runCommand(command));
        }

        @Override
        public void later(@NotNull Runnable task,long delayMillis){
            if(delayMillis<=0)ClientDetectorFabric.get().runSync(task);
            else ClientDetectorFabric.get().runLater(task,delayMillis);
        }

        @Override
        public void webhookBlacklist(@NotNull Punisher.Target target,@NotNull String detail,int strike){
            //Peut être appelé hors du thread du serveur (sanctions graduées) : la liste des joueurs se lit sur ce thread
            ClientDetectorFabric.get().runSync(()->{
                final ServerPlayer p=player(target.id());
                if(p!=null)webhook("blacklist",p,Map.of("reason",detail,"strike",String.valueOf(strike)));
            });
        }

        @Override
        public @NotNull String raw(@NotNull String key){
            return ClientDetectorFabric.get().messages().raw(key);
        }

        @Override
        public HistoryManager history(){
            return HistoryService.get();
        }
    };

    /** Cible des sanctions : retrouve le joueur à chaque action (il peut s'être déconnecté entre-temps). */
    private static @NotNull Punisher.Target target(@NotNull UUID id,@NotNull String name){
        return new Punisher.Target(){
            @Override public @NotNull UUID id(){return id;}
            @Override public @NotNull String name(){return name;}
            @Override public boolean online(){return player(id)!=null;}

            @Override
            public void kick(String rawMessage){
                final ServerPlayer p=player(id);
                final FabricMessages m=ClientDetectorFabric.get().messages();
                if(p!=null)p.connection.disconnect(rawMessage==null?m.get("blacklist-default-kick",false):m.format(rawMessage));
            }

            @Override
            public void ban(@NotNull String value){
                //Même si le joueur s'est déconnecté pendant le délai de grâce
                ClientDetectorFabric.get().runSync(()->FabricDetector.ban(id,name,value));
            }

            @Override
            public void message(@NotNull String rawMessage){
                ClientDetectorFabric.get().runSync(()->{
                    final ServerPlayer p=player(id);
                    if(p!=null)p.sendSystemMessage(ClientDetectorFabric.get().messages().format(rawMessage));
                });
            }

            @Override
            public void showGrace(int seconds){
                ClientDetectorFabric.get().runSync(()->{
                    final ServerPlayer p=player(id);
                    if(p==null)return;
                    final FabricMessages m=ClientDetectorFabric.get().messages();
                    p.connection.send(new ClientboundSetTitlesAnimationPacket(5,seconds*20,5));
                    p.connection.send(new ClientboundSetSubtitleTextPacket(m.get("grace-subtitle",false,"%seconds%",String.valueOf(seconds))));
                    p.connection.send(new ClientboundSetTitleTextPacket(m.get("grace-title",false)));
                });
            }
        };
    }

    /** Historique : client jamais vu, changement depuis la dernière connexion, puis enregistrement. */
    private static void recordJoin(@NotNull ServerPlayer p,@NotNull String brand){
        final HistoryManager history=HistoryService.get();
        if(history==null)return;
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final Settings st=plugin.settings();
        final UUID id=p.getUUID();
        final String name=p.getPlainTextName();
        final boolean bedrock=isBedrock(p);
        plugin.runAsync(()->{
            final boolean fresh=history.isNewClient(plugin.baseBrand(brand))&&st.alertUnknownClient;
            final String previous=history.record(id,name,brand,bedrock);
            plugin.runSync(()->{
                final ServerPlayer still=player(id);
                if(fresh){
                    broadcast(plugin.messages().get("alert-unknown-client",true,"%player%",name,"%brand%",brand));
                    if(still!=null&&st.webhookAlertUnknown)webhook("unknown",still,Map.of("client",brand));
                }
                if(previous!=null&&!previous.equals(brand)&&st.historyAlertOnChange){
                    broadcast(plugin.messages().get("alert-login-change",true,"%player%",name,"%old%",previous,"%new%",brand));
                    if(still!=null&&plugin.config().getBoolean("webhooks.alert-client-change",true))webhook("change",still,Map.of("old",previous,"new",brand));
                }
            });
        });
    }

    /**
     * Ban : "proxy" le confie à ClientDetectorExtra sur Velocity (plugin de sanctions du proxy),
     * "custom" lance la commande de la config, sinon ban vanilla (liste de bans du serveur, durée gérée).
     */
    static void ban(@NotNull ServerPlayer p,@NotNull String value){
        ban(p.getUUID(),p.getPlainTextName(),value);
    }

    /** Ban par UUID et pseudo : fonctionne aussi si le joueur vient de se déconnecter (thread du serveur). */
    static void ban(@NotNull UUID id,@NotNull String name,@NotNull String value){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final Settings st=plugin.settings();
        final MinecraftServer server=plugin.server();
        if(server==null)return;
        final ServerPlayer p=server.getPlayerList().getPlayer(id);
        switch(st.banPlugin){
            case "proxy"->{
                //Le message passe par une connexion : celle du joueur, sinon celle de n'importe quel joueur connecté
                final ServerPlayer carrier=p!=null?p:server.getPlayerList().getPlayers().stream().findFirst().orElse(null);
                plugin.debug("Ban de "+name+" relayé au proxy : "+value);
                if(carrier!=null)ServerPlayNetworking.send(carrier,new ProxyPayload(ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.BAN,name,value))));
                else plugin.logger().warning("Ban de "+name+" non relayé : aucun joueur connecté pour porter le message au proxy.");
            }
            case "custom"->runCommand(BanCommands.build(st,"custom",false,name,value));
            default->{
                final String[] dr=BanCommands.splitDuration(st,value);
                final long ms=dr[0].isEmpty()?0:BanCommands.parseMillis(dr[0]);
                final Date expires=ms>0?new Date(System.currentTimeMillis()+ms):null;
                server.getPlayerList().getBans().add(new UserBanListEntry(new NameAndId(id,name),new Date(),"ClientDetectorExtra",expires,dr[1].isEmpty()?null:dr[1]));
                plugin.debug("Ban vanilla de "+name+" ("+(expires==null?"permanent":dr[0])+") : "+dr[1]);
                if(p!=null)p.connection.disconnect(dr[1].isEmpty()?plugin.messages().get("blacklist-default-kick",false):plugin.messages().format(Sanitize.forMiniMessage(dr[1])));
            }
        }
    }

    static void runCommand(@NotNull String command){
        final MinecraftServer server=ClientDetectorFabric.get().server();
        if(server!=null)server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),command);
    }

    //ALERTES

    static void broadcast(@NotNull Component message){
        broadcast(message,true);
    }

    /** @param forward true : aussi envoyée au proxy pour le staff des autres serveurs (network.enabled) */
    static void broadcast(@NotNull Component message,boolean forward){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        if(forward&&plugin.config().getBoolean("network.enabled",false))sendAlertToProxy(message);
        final MinecraftServer server=plugin.server();
        if(server!=null&&plugin.config().getBoolean("notify-admin",true)){
            final String perm=plugin.adminPermission();
            for(final ServerPlayer p:server.getPlayerList().getPlayers())
                if(!FabricCommand.alertsDisabled(p.getUUID())&&FabricPermissions.has(p,perm,true))p.sendSystemMessage(message);
        }
        if(plugin.config().getBoolean("notify-console",true))plugin.logger().info(message.getString());
    }

    /** Envoie une alerte au proxy (JSON Minecraft) via n'importe quel joueur connecté. */
    private static void sendAlertToProxy(@NotNull Component message){
        final MinecraftServer server=ClientDetectorFabric.get().server();
        if(server==null||server.getPlayerList().getPlayers().isEmpty())return;
        final ServerPlayer carrier=server.getPlayerList().getPlayers().getFirst();
        final String json=ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE,message).getOrThrow().toString();
        ServerPlayNetworking.send(carrier,new ProxyPayload(ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.ALERT,"",json))));
    }

    /**
     * Message du proxy (verdict). Un joueur pourrait le forger sur sa propre connexion : il n'est appliqué qu'au
     * joueur qui l'a envoyé, et seulement si le réseau est activé (le verdict ne fait que monter).
     */
    static void onProxyMessage(@NotNull ServerPlayer p,byte[] data){
        if(!ClientDetectorFabric.get().config().getBoolean("network.enabled",false))return;
        final ProxyProtocol.Message m=ProxyProtocol.decode(data);
        if(m==null||!m.type().equals(ProxyProtocol.VERDICT)||!m.player().equalsIgnoreCase(p.getPlainTextName()))return;
        final int sep=m.value().indexOf('|');
        try{
            final VerdictStore.Level level=VerdictStore.Level.valueOf(sep>0?m.value().substring(0,sep):m.value());
            if(level!=VerdictStore.Level.CLEAN)VerdictStore.flag(p.getUUID(),level,"proxy: "+(sep>0?m.value().substring(sep+1):""));
        }catch(IllegalArgumentException ignored){}
    }

    private static void joinWebhook(@NotNull ServerPlayer p,@NotNull String brand){
        final YamlConfigSource c=ClientDetectorFabric.get().config();
        final boolean send=(c.getBoolean("webhooks.alert-bedrock",true)&&isBedrock(p))
                ||c.getBoolean("webhooks.all-clients",false)
                ||c.getStringList("webhooks.alert-brands").stream().anyMatch(k->brand.toLowerCase().contains(k.toLowerCase()));
        if(send)webhook("join",p,Map.of("client",brand));
    }

    private static void webhook(@NotNull String type,@NotNull ServerPlayer p,@NotNull Map<String,String> extra){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final YamlConfigSource c=plugin.config();
        if(!c.getBoolean("webhooks.enabled",false))return;
        final Map<String,String> values=new HashMap<>(extra);
        values.putIfAbsent("player",p.getPlainTextName());
        values.putIfAbsent("uuid",p.getStringUUID());
        values.putIfAbsent("client",brand(p));
        values.putIfAbsent("bedrock",plugin.messages().plain(isBedrock(p)?"bool-yes":"bool-no"));
        final List<String> mods=modsDisplay(p);
        values.putIfAbsent("mods",mods.isEmpty()?"-":String.join(", ",mods));
        values.putIfAbsent("mods-count",String.valueOf(mods.size()));
        values.putIfAbsent("verdict",plugin.messages().plain("verdict-"+VerdictStore.get(p.getUUID()).name().toLowerCase(Locale.ROOT)));
        final Map<String,String> colors=new HashMap<>();
        for(final String t:List.of("join","change","blacklist","unknown")){
            final String color=c.getString("webhooks.embed.colors."+t,null);
            if(color!=null)colors.put(t,color);
        }
        final String url=c.getString("webhooks.url","");
        Webhooks.send(url==null?"":url,c.getBoolean("webhooks.embed.enabled",true),type,values,colors,plugin.messages()::plain);
    }

    //INFOS JOUEUR

    static ServerPlayer player(@NotNull UUID id){
        final MinecraftServer server=ClientDetectorFabric.get().server();
        return server==null?null:server.getPlayerList().getPlayer(id);
    }

    public static @NotNull String brand(@NotNull ServerPlayer p){
        return brands.getOrDefault(p.getUUID(),"Unknown");
    }

    public static @NotNull List<String> mods(@NotNull ServerPlayer p){
        final Set<String> ignored=new HashSet<>(ClientDetectorFabric.get().config().getStringList("mods.ignored"));
        final List<String> list=new ArrayList<>();
        for(final String ns:namespaces.getOrDefault(p.getUUID(),Set.of()))if(!ignored.contains(ns))list.add(ns);
        for(final String mod:probeMods.getOrDefault(p.getUUID(),Set.of()))if(!list.contains(mod))list.add(mod);
        Collections.sort(list);
        return list;
    }

    public static @NotNull List<String> modsDisplay(@NotNull ServerPlayer p){
        final List<String> out=new ArrayList<>();
        for(final String ns:mods(p)){
            final String name=ClientDetectorFabric.get().settings().knownMods.get(ns);
            out.add(name==null?ns:name+" ("+ns+")");
        }
        return out;
    }

    //Floodgate (Fabric) via réflexion, sinon UUID Bedrock (bits de poids fort à zéro)
    private static Object floodgate;
    private static Method floodgateCheck;
    private static boolean floodgateResolved;

    public static boolean isBedrock(@NotNull ServerPlayer p){
        resolveFloodgate();
        if(floodgateCheck!=null){
            try{
                return (boolean)floodgateCheck.invoke(floodgate,p.getUUID());
            }catch(Throwable ignored){}
        }
        return p.getUUID().getMostSignificantBits()==0;
    }

    /** Résolu une seule fois, sous verrou (appelé depuis plusieurs threads). */
    private static synchronized void resolveFloodgate(){
        if(!floodgateResolved){
            floodgateResolved=true;
            try{
                final Class<?> c=Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                floodgate=c.getMethod("getInstance").invoke(null);
                floodgateCheck=c.getMethod("isFloodgatePlayer",UUID.class);
            }catch(Throwable ignored){}
        }
    }
}
