package santexfr.fabric;

import net.fabricmc.fabric.api.networking.v1.ClientboundConfigurationChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ClientboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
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
    public static void onBrand(@NotNull UUID id,@NotNull String name,@NotNull String brand){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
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
            if(!channel.getNamespace().equals("minecraft"))set.add(channel.getNamespace().toLowerCase(Locale.ROOT));
        }
    }

    private static void onJoin(@NotNull ServerPlayer p){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final UUID id=p.getUUID();
        online.add(id);
        final String brand=brand(p);
        broadcast(plugin.messages().get("player-info",true,"%player%",p.getPlainTextName(),"%brand%",brand,
                "%is_bedrock%",plugin.messages().plain(isBedrock(p)?"bool-yes":"bool-no")));
        evaluate(p,RuleEngine.Phase.JOIN);
        plugin.runLater(()->{
            final ServerPlayer still=player(id);
            if(still==null)return;
            evaluate(still,RuleEngine.Phase.MODS);
            joinWebhook(still,brand(still));
        },MODS_DELAY_MS);
    }

    private static void onQuit(@NotNull UUID id){
        online.remove(id);
        brands.remove(id);
        namespaces.remove(id);
        VerdictStore.clear(id);
        RuleEngine.clear(id);
    }

    //RÈGLES

    public static @NotNull RuleContext context(@NotNull ServerPlayer p){
        return new RuleContext(brand(p),isBedrock(p),Set.copyOf(namespaces.getOrDefault(p.getUUID(),Set.of())),mods(p),null);
    }

    private static void evaluate(@NotNull ServerPlayer p,@NotNull RuleEngine.Phase phase){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        if(FabricPermissions.has(p,"clientdetector.bypass.blacklist",false))return;
        final Settings st=plugin.settings();
        for(final RuleEngine.Match match:RuleEngine.evaluate(p.getUUID(),st.rules,context(p),phase)){
            final Rule rule=match.rule();
            plugin.debug("Règle \""+rule.name+"\" déclenchée pour "+p.getPlainTextName()+" : "+match.detail());
            if(rule.verdict!=VerdictStore.Level.CLEAN)VerdictStore.flag(p.getUUID(),rule.verdict,rule.reason+" ("+match.detail()+")");

            final String template=plugin.messages().raw("alert-rule").replace("%rule%",rule.name).replace("%reason%",rule.reason);
            if(rule.punish&&st.blacklistEnabled){
                punish(p,match.detail(),template);
            }else if(rule.alert){
                broadcast(plugin.messages().format(plugin.messages().raw("prefix")+template,"%player%",p.getPlainTextName(),"%brand%",match.detail()));
            }
        }
    }

    //SANCTIONS

    private static void punish(@NotNull ServerPlayer p,@NotNull String detail,@NotNull String alertTemplate){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final FabricMessages m=plugin.messages();
        final Settings st=plugin.settings();
        final String name=p.getPlainTextName();
        if(st.observeOnly){
            broadcast(m.format(m.raw("prefix")+m.raw("alert-observe")+alertTemplate,"%player%",name,"%brand%",detail));
            return;
        }
        List<String> actions=st.actions;
        if(st.repeatEnabled&&Actions.containsKick(actions)){
            final int kicks=Actions.recordKick(p.getUUID(),st.repeatWithinMinutes);
            if(kicks>=st.repeatKicks&&!st.repeatActions.isEmpty()){
                Actions.resetKicks(p.getUUID());
                broadcast(m.get("alert-repeat",true,"%player%",name,"%kicks%",String.valueOf(kicks),"%minutes%",String.valueOf(st.repeatWithinMinutes)));
                actions=st.repeatActions;
            }
        }
        plugin.debug("Actions pour "+name+" ("+detail+") : "+actions);

        final UUID id=p.getUUID();
        final long delayMs=st.kickDelaySeconds*1000L;
        boolean graceShown=false;
        for(final String action:actions){
            final String[] parts=action.split(":",2);
            final String type=parts[0].trim().toUpperCase(Locale.ROOT);
            final String value=parts.length>1?parts[1].replace("%player%",name).replace("%brand%",detail):"";
            final boolean disconnects=type.equals("KICK")||type.equals("BAN");
            if(disconnects&&delayMs>0&&!graceShown){
                graceShown=true;
                p.connection.send(new ClientboundSetTitlesAnimationPacket(5,st.kickDelaySeconds*20,5));
                p.connection.send(new ClientboundSetSubtitleTextPacket(m.get("grace-subtitle",false,"%seconds%",String.valueOf(st.kickDelaySeconds))));
                p.connection.send(new ClientboundSetTitleTextPacket(m.get("grace-title",false)));
            }
            final long delay=disconnects?delayMs:0;
            switch(type){
                case "KICK"->plugin.runLater(()->{
                    final ServerPlayer target=player(id);
                    if(target!=null)target.connection.disconnect(value.isEmpty()?m.get("blacklist-default-kick",false):m.format(value));
                },delay);
                case "BAN"->plugin.runLater(()->{
                    final ServerPlayer target=player(id);
                    if(target!=null)ban(target,value);
                },delay);
                case "COMMAND"->plugin.runSync(()->runCommand(value));
                case "MESSAGE"->p.sendSystemMessage(m.format(value));
                case "NOTIFY"->{
                    broadcast(m.format(m.raw("prefix")+alertTemplate,"%player%",name,"%brand%",detail));
                    if(st.webhookAlertBlacklist)webhook("blacklist",p,Map.of("reason",detail,"strike","0"));
                }
                default->plugin.logger().warning("Action inconnue : "+action);
            }
        }
    }

    /**
     * Ban : "proxy" le confie à ClientDetectorExtra sur Velocity (plugin de sanctions du proxy),
     * "custom" lance la commande de la config, sinon ban vanilla (liste de bans du serveur, durée gérée).
     */
    private static void ban(@NotNull ServerPlayer p,@NotNull String value){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final Settings st=plugin.settings();
        switch(st.banPlugin){
            case "proxy"->{
                plugin.debug("Ban de "+p.getPlainTextName()+" relayé au proxy : "+value);
                ServerPlayNetworking.send(p,new ProxyPayload(ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.BAN,p.getPlainTextName(),value))));
            }
            case "custom"->runCommand(BanCommands.build(st,"custom",false,p.getPlainTextName(),value));
            default->{
                final String[] dr=BanCommands.splitDuration(st,value);
                final long ms=dr[0].isEmpty()?0:BanCommands.parseMillis(dr[0]);
                final Date expires=ms>0?new Date(System.currentTimeMillis()+ms):null;
                final MinecraftServer server=plugin.server();
                if(server==null)return;
                server.getPlayerList().getBans().add(new UserBanListEntry(p.nameAndId(),new Date(),"ClientDetectorExtra",expires,dr[1].isEmpty()?null:dr[1]));
                plugin.debug("Ban vanilla de "+p.getPlainTextName()+" ("+(expires==null?"permanent":dr[0])+") : "+dr[1]);
                p.connection.disconnect(dr[1].isEmpty()?plugin.messages().get("blacklist-default-kick",false):plugin.messages().format(dr[1]));
            }
        }
    }

    private static void runCommand(@NotNull String command){
        final MinecraftServer server=ClientDetectorFabric.get().server();
        if(server!=null)server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),command);
    }

    //ALERTES

    static void broadcast(@NotNull Component message){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final MinecraftServer server=plugin.server();
        if(server!=null&&plugin.config().getBoolean("notify-admin",true)){
            final String perm=plugin.adminPermission();
            for(final ServerPlayer p:server.getPlayerList().getPlayers())
                if(!FabricCommand.alertsDisabled(p.getUUID())&&FabricPermissions.has(p,perm,true))p.sendSystemMessage(message);
        }
        if(plugin.config().getBoolean("notify-console",true))plugin.logger().info(message.getString());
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
        if(!floodgateResolved){
            floodgateResolved=true;
            try{
                final Class<?> c=Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                floodgate=c.getMethod("getInstance").invoke(null);
                floodgateCheck=c.getMethod("isFloodgatePlayer",UUID.class);
            }catch(Throwable ignored){}
        }
        if(floodgateCheck!=null){
            try{
                return (boolean)floodgateCheck.invoke(floodgate,p.getUUID());
            }catch(Throwable ignored){}
        }
        return p.getUUID().getMostSignificantBits()==0;
    }
}
