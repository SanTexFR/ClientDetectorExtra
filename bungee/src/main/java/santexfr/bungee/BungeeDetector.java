package santexfr.bungee;

import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.chat.ComponentSerializer;
import net.md_5.bungee.event.EventHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.common.*;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Détection au niveau du proxy : brand (PlayerClientBrandEvent), canaux (PlayerChannelRegisterEvent),
 * règles, sanctions et alertes. Reçoit aussi les demandes de ban des serveurs Paper.
 */
public final class BungeeDetector implements Listener{
    /** Délai avant d'évaluer les règles qui ont besoin des canaux (le client les enregistre après la connexion). */
    private static final long MODS_DELAY_MS=4000L;

    private final ClientDetectorBungee plugin;
    private final Map<UUID,String> brands=new ConcurrentHashMap<>();
    private final Map<UUID,Set<String>> namespaces=new ConcurrentHashMap<>();

    BungeeDetector(@NotNull ClientDetectorBungee plugin){
        this.plugin=plugin;
    }

    //ÉVÉNEMENTS

    /**
     * Brand (minecraft:brand) et canaux (minecraft:register) envoyés par le client : lus puis transmis normalement.
     * Le canal clientdetector:main n'est accepté que d'un serveur, jamais d'un joueur, et n'est jamais relayé.
     */
    @EventHandler
    public void onPluginMessage(PluginMessageEvent e){
        final String tag=e.getTag();
        if(e.getSender() instanceof ProxiedPlayer p){
            if(tag.equals(ProxyProtocol.CHANNEL)){
                e.setCancelled(true);
                return;
            }
            //Noms 1.13+ et anciens noms (1.8 - 1.12)
            if(tag.equals("minecraft:brand")||tag.equals("MC|Brand"))onBrand(p,Sanitize.brandPayload(e.getData()));
            else if(tag.equals("minecraft:register")||tag.equals("REGISTER"))onChannels(p,new String(e.getData(),StandardCharsets.UTF_8).split("\0"));
            return;
        }
        //Un vrai message serveur -> proxy vise toujours la connexion d'un joueur
        if(!tag.equals(ProxyProtocol.CHANNEL)||!(e.getSender() instanceof Server server)||!(e.getReceiver() instanceof ProxiedPlayer))return;
        e.setCancelled(true);
        final ProxyProtocol.Message message=ProxyProtocol.decode(e.getData());
        if(message==null)return;
        if(message.type().equals(ProxyProtocol.ALERT)){
            relayAlert(server,message.value());
            return;
        }
        if(!message.type().equals(ProxyProtocol.BAN))return;
        plugin.debug("Ban demandé par "+server.getInfo().getName()+" pour "+message.player()+" : "+message.value());
        final ProxiedPlayer target=plugin.getProxy().getPlayer(message.player());
        if(target!=null)ban(target,message.value());
        else runBanCommand(message.player(),message.value());
    }

    private void onBrand(@NotNull ProxiedPlayer p,@NotNull String brand){
        final String previous=brands.put(p.getUniqueId(),brand);
        plugin.debug("Brand reçu de "+p.getName()+" : \""+brand+"\"");

        //Brand vide : posé par défaut si le client n'a rien envoyé à temps ; le vrai brand compte comme le premier
        if(previous!=null&&!previous.isEmpty()){
            //Changement de client en pleine session
            if(!previous.equals(brand)){
                broadcast(plugin.messages().get("alert-ingame-change",true,"%player%",p.getName(),"%old%",previous,"%new%",brand));
                if(plugin.config().getBoolean("webhooks.alert-client-change",true))webhook("change",p,Map.of("old",previous,"new",brand));
            }
            return;
        }

        broadcast(plugin.messages().get("player-info",true,"%player%",p.getName(),"%brand%",brand,
                "%is_bedrock%",plugin.messages().plain(isBedrock(p)?"bool-yes":"bool-no")));
        evaluate(p,RuleEngine.Phase.JOIN);
        recordJoin(p,brand);
        plugin.runLater(()->{
            if(p.isConnected()){
                evaluate(p,RuleEngine.Phase.MODS);
                alertNewNamespaces(p);
                joinWebhook(p,brand);
            }
        },MODS_DELAY_MS);
    }

    private void onChannels(@NotNull ProxiedPlayer p,@NotNull String[] channels){
        final Set<String> set=namespaces.computeIfAbsent(p.getUniqueId(),k->ConcurrentHashMap.newKeySet());
        for(final String channel:channels){
            //Nom forgé (vide, caractères interdits) : ignoré, il ne doit pas compter comme un mod
            final String ns=Sanitize.channelNamespace(channel);
            if(ns==null)continue;
            plugin.debug("Canal enregistré par "+p.getName()+" : "+channel);
            if(!ProxyProtocol.isInternalNamespace(ns)&&plugin.settings().modsEnabled)set.add(ns);
        }
    }

    /** Oublie les joueurs partis sans événement de déconnexion. */
    void sweep(@NotNull Set<UUID> online){
        brands.keySet().retainAll(online);
        namespaces.keySet().retainAll(online);
    }

    @EventHandler
    public void onDisconnect(PlayerDisconnectEvent e){
        final UUID id=e.getPlayer().getUniqueId();
        brands.remove(id);
        namespaces.remove(id);
        VerdictStore.clear(id);
        Punisher.clear(id);
        RuleEngine.clear(id);
    }

    /** Historique : client jamais vu, changement depuis la dernière connexion, puis enregistrement. */
    private void recordJoin(@NotNull ProxiedPlayer p,@NotNull String brand){
        final HistoryManager history=HistoryService.get();
        if(history==null)return;
        final Settings st=plugin.settings();
        final boolean bedrock=isBedrock(p);
        plugin.runAsync(()->{
            if(history.isNewClient(plugin.baseBrand(brand))&&st.alertUnknownClient){
                broadcast(plugin.messages().get("alert-unknown-client",true,"%player%",p.getName(),"%brand%",brand));
                if(st.webhookAlertUnknown)webhook("unknown",p,Map.of("client",brand));
            }
            final String previous=history.record(p.getUniqueId(),p.getName(),brand,bedrock);
            if(previous!=null&&!previous.equals(brand)&&st.historyAlertOnChange){
                broadcast(plugin.messages().get("alert-login-change",true,"%player%",p.getName(),"%old%",previous,"%new%",brand));
                if(plugin.config().getBoolean("webhooks.alert-client-change",true))webhook("change",p,Map.of("old",previous,"new",brand));
            }
        });
    }

    /** Alerte d'un serveur : diffusée au staff du réseau, sauf à ceux déjà sur ce serveur (ils l'ont reçue). */
    private void relayAlert(@NotNull Server source,@NotNull String json){
        if(!plugin.config().getBoolean("network.relay-alerts",true))return;
        final BaseComponent alert;
        try{
            alert=ComponentSerializer.deserialize(json);
        }catch(RuntimeException ex){
            return;
        }
        final String serverName=source.getInfo().getName();
        final BaseComponent message=new TextComponent(plugin.messages().format(plugin.messages().raw("network-alert-prefix"),"%server%",serverName),alert);
        final String perm=plugin.adminPermission();
        for(final ProxiedPlayer p:plugin.getProxy().getPlayers()){
            final boolean sameServer=p.getServer()!=null&&p.getServer().getInfo().getName().equals(serverName);
            if(!sameServer&&p.hasPermission(perm)&&!BungeeCommand.alertsDisabled(p.getUniqueId()))p.sendMessage(message);
        }
    }

    /** Arrivée sur un serveur : on lui transmet le verdict du joueur (s'il n'est pas CLEAN). */
    @EventHandler
    public void onServerConnected(ServerSwitchEvent e){
        sendVerdict(e.getPlayer());
    }

    /** Envoie le verdict du joueur au serveur où il se trouve, sur sa propre connexion. */
    private void sendVerdict(@NotNull ProxiedPlayer p){
        if(!plugin.config().getBoolean("network.share-verdict",true))return;
        final VerdictStore.Level level=VerdictStore.get(p.getUniqueId());
        if(level==VerdictStore.Level.CLEAN)return;
        final String value=level.name()+"|"+String.join(", ",VerdictStore.reasons(p.getUniqueId()));
        if(p.getServer()!=null)p.getServer().sendData(ProxyProtocol.CHANNEL,
                ProxyProtocol.encode(new ProxyProtocol.Message(ProxyProtocol.VERDICT,p.getName(),value)));
    }

    /** Alerte "nouveau mod" : canaux jamais vus sur le réseau. */
    private void alertNewNamespaces(@NotNull ProxiedPlayer p){
        if(!plugin.settings().alertUnknownNamespaces)return;
        final List<String> fresh=KnownNamespaces.register(mods(p));
        if(fresh.isEmpty())return;
        final List<String> names=new ArrayList<>();
        for(final String ns:fresh){
            final String name=plugin.settings().knownMods.get(ns);
            names.add(name==null?ns:name+" ("+ns+")");
        }
        broadcast(plugin.messages().get("alert-unknown-namespace",true,"%player%",p.getName(),"%mods%",String.join(", ",names)));
    }

    /** Le client n'a envoyé aucun brand quelques secondes après sa connexion : évalué avec un brand vide. */
    void onNoBrand(@NotNull ProxiedPlayer p){
        if(brands.containsKey(p.getUniqueId()))return;
        onBrand(p,"");
    }

    /** Canaux pris en compte par les règles : sans ceux ignorés dans la config (mods.ignored). */
    private @NotNull Set<String> ruleNamespaces(@NotNull UUID id){
        final Set<String> out=new HashSet<>(namespaces.getOrDefault(id,Set.of()));
        out.removeAll(plugin.settings().modsIgnored);
        return out;
    }

    //RÈGLES

    /** Ce qu'on sait du joueur pour les règles. */
    public @NotNull RuleContext context(@NotNull ProxiedPlayer p){
        return new RuleContext(brand(p),isBedrock(p),ruleNamespaces(p.getUniqueId()),
                mods(p),null);
    }

    private List<RuleEngine.Match> evaluate(@NotNull ProxiedPlayer p,@NotNull RuleEngine.Phase phase){
        final Settings st=plugin.settings();
        //Permission bypass, ou admin avec blacklist.admins-bypass : ni règle, ni sanction
        if(p.hasPermission("clientdetector.bypass.blacklist")||(st.adminsBypass&&p.hasPermission(plugin.adminPermission())))return List.of();
        final List<RuleEngine.Match> matches=RuleEngine.evaluate(p.getUniqueId(),st.rules,context(p),phase);
        Detections.apply(p.getUniqueId(),p.getName(),matches,new Detections.Sink(){
            @Override
            public void flag(@NotNull VerdictStore.Level level,@NotNull String reason){
                VerdictStore.flag(p.getUniqueId(),level,reason);
                sendVerdict(p);
            }

            @Override
            public void punish(@NotNull String detail,@NotNull String template){
                BungeeDetector.this.punish(p,detail,template);
            }

            @Override
            public void alert(@NotNull String template,@NotNull String detail){
                broadcast(plugin.messages().format(plugin.messages().raw("prefix")+template,"%player%",p.getName(),"%brand%",detail));
            }

            @Override
            public @NotNull String raw(@NotNull String key){
                return plugin.messages().raw(key);
            }
        });
        return matches;
    }

    //SANCTIONS

    private void punish(@NotNull ProxiedPlayer p,@NotNull String detail,@NotNull String alertTemplate){
        Punisher.punish(host,target(p),detail,alertTemplate);
    }

    /** Ce que le proxy fournit aux sanctions communes. */
    private final Punisher.Host host=new Punisher.Host(){
        @Override
        public void notifyStaff(@NotNull String rawTemplate,@NotNull String... placeholders){
            broadcast(plugin.messages().format(rawTemplate,placeholders));
        }

        @Override
        public void runCommand(@NotNull String command){
            plugin.getProxy().getPluginManager().dispatchCommand(plugin.getProxy().getConsole(),command);
        }

        @Override
        public void later(@NotNull Runnable task,long delayMillis){
            if(delayMillis<=0)task.run();
            else plugin.runLater(task,delayMillis);
        }

        @Override
        public void webhookBlacklist(@NotNull Punisher.Target target,@NotNull String detail,int strike){
            final ProxiedPlayer p=plugin.getProxy().getPlayer(target.id());
            if(p!=null)webhook("blacklist",p,Map.of("reason",detail,"strike",String.valueOf(strike)));
        }

        @Override
        public @NotNull String raw(@NotNull String key){
            return plugin.messages().raw(key);
        }

        @Override
        public HistoryManager history(){
            return HistoryService.get();
        }
    };

    private @NotNull Punisher.Target target(@NotNull ProxiedPlayer p){
        return new Punisher.Target(){
            @Override public @NotNull UUID id(){return p.getUniqueId();}
            @Override public @NotNull String name(){return p.getName();}
            @Override public boolean online(){return p.isConnected();}

            @Override
            public void kick(String rawMessage){
                p.disconnect(rawMessage==null?plugin.messages().get("blacklist-default-kick",false):plugin.messages().format(rawMessage));
            }

            @Override
            public void ban(@NotNull String value){
                BungeeDetector.this.ban(p,value);
            }

            @Override
            public void message(@NotNull String rawMessage){
                p.sendMessage(plugin.messages().format(rawMessage));
            }

            @Override
            public void showGrace(int seconds){
                ProxyServer.getInstance().createTitle()
                        .title(plugin.messages().get("grace-title",false))
                        .subTitle(plugin.messages().get("grace-subtitle",false,"%seconds%",String.valueOf(seconds)))
                        .fadeIn(5).stay(seconds*20).fadeOut(5).send(p);
            }
        };
    }

    /** Bannit avec le plugin de sanctions du proxy ; sans plugin, le joueur est seulement expulsé. */
    private void ban(@NotNull ProxiedPlayer p,@NotNull String value){
        if(resolveBanPlugin()==null){
            plugin.logger().warning("Aucun plugin de sanctions sur le proxy (LiteBans, LibertyBans, AdvancedBan) : "+p.getName()+" est seulement expulsé.");
            final String reason=BanCommands.splitDuration(plugin.settings(),value)[1];
            if(p.isConnected())p.disconnect(reason.isEmpty()?plugin.messages().get("blacklist-default-kick",false):plugin.messages().format(reason));
            return;
        }
        runBanCommand(p.getName(),value);
    }

    private void runBanCommand(@NotNull String player,@NotNull String value){
        final String banPlugin=resolveBanPlugin();
        if(banPlugin==null){
            plugin.logger().warning("Ban de "+player+" ignoré : aucun plugin de sanctions sur le proxy.");
            return;
        }
        final String cmd=BanCommands.build(plugin.settings(),banPlugin,false,player,value);
        plugin.debug("Ban de "+player+" : /"+cmd);
        plugin.getProxy().getPluginManager().dispatchCommand(plugin.getProxy().getConsole(),cmd);
    }

    /** Plugin de sanctions à utiliser sur le proxy, ou null s'il n'y en a pas. */
    private @Nullable String resolveBanPlugin(){
        final String configured=plugin.settings().banPlugin;
        if(configured.equals("custom")||configured.equals("litebans")||configured.equals("libertybans")||configured.equals("advancedban"))return configured;
        for(final String id:List.of("litebans","libertybans","advancedban")){
            if(plugin.getProxy().getPluginManager().getPlugins().stream().anyMatch(pl->pl.getDescription().getName().equalsIgnoreCase(id)))return id;
        }
        return null;
    }

    //ALERTES

    private void broadcast(@NotNull BaseComponent message){
        final boolean admins=plugin.config().getBoolean("notify-admin",true);
        if(admins){
            final String perm=plugin.adminPermission();
            for(final ProxiedPlayer p:plugin.getProxy().getPlayers())
                if(p.hasPermission(perm)&&!BungeeCommand.alertsDisabled(p.getUniqueId()))p.sendMessage(message);
        }
        if(plugin.config().getBoolean("notify-console",true))plugin.getProxy().getConsole().sendMessage(message);
    }

    private void joinWebhook(@NotNull ProxiedPlayer p,@NotNull String brand){
        final Settings st=plugin.settings();
        final YamlConfigSource c=plugin.config();
        final boolean send=(c.getBoolean("webhooks.alert-bedrock",true)&&isBedrock(p))
                ||c.getBoolean("webhooks.all-clients",false)
                ||c.getStringList("webhooks.alert-brands").stream().anyMatch(k->brand.toLowerCase().contains(k.toLowerCase()));
        if(send&&st!=null)webhook("join",p,Map.of("client",brand));
    }

    private void webhook(@NotNull String type,@NotNull ProxiedPlayer p,@NotNull Map<String,String> extra){
        final YamlConfigSource c=plugin.config();
        if(!c.getBoolean("webhooks.enabled",false))return;
        final Map<String,String> values=new HashMap<>(extra);
        values.putIfAbsent("player",p.getName());
        values.putIfAbsent("uuid",p.getUniqueId().toString());
        values.putIfAbsent("client",brand(p));
        values.putIfAbsent("bedrock",plugin.messages().plain(isBedrock(p)?"bool-yes":"bool-no"));
        final List<String> mods=modsDisplay(p);
        values.putIfAbsent("mods",mods.isEmpty()?"-":String.join(", ",mods));
        values.putIfAbsent("mods-count",String.valueOf(mods.size()));
        values.putIfAbsent("verdict",plugin.messages().plain("verdict-"+VerdictStore.get(p.getUniqueId()).name().toLowerCase(Locale.ROOT)));
        final Map<String,String> colors=new HashMap<>();
        for(final String t:List.of("join","change","blacklist","unknown")){
            final String color=c.getString("webhooks.embed.colors."+t,null);
            if(color!=null)colors.put(t,color);
        }
        final String url=c.getString("webhooks.url","");
        Webhooks.send(url==null?"":url,c.getBoolean("webhooks.embed.enabled",true),type,values,colors,plugin.messages()::plain);
    }

    //INFOS JOUEUR

    public @NotNull String brand(@NotNull ProxiedPlayer p){
        return brands.getOrDefault(p.getUniqueId(),"Unknown");
    }

    /** Mods détectés (canaux hors liste ignorée). */
    public @NotNull List<String> mods(@NotNull ProxiedPlayer p){
        final Set<String> ignored=plugin.settings().modsIgnored;
        final List<String> list=new ArrayList<>();
        for(final String ns:namespaces.getOrDefault(p.getUniqueId(),Set.of()))if(!ignored.contains(ns))list.add(ns);
        Collections.sort(list);
        return list;
    }

    /** Mods avec leur nom lisible quand il est connu. */
    public @NotNull List<String> modsDisplay(@NotNull ProxiedPlayer p){
        final List<String> out=new ArrayList<>();
        for(final String ns:mods(p)){
            final String name=plugin.settings().knownMods.get(ns);
            out.add(name==null?ns:name+" ("+ns+")");
        }
        return out;
    }

    //Floodgate (BungeeCord) via réflexion, sinon UUID Bedrock (bits de poids fort à zéro)
    private Object floodgate;
    private Method floodgateCheck;
    private boolean floodgateResolved;

    public boolean isBedrock(@NotNull ProxiedPlayer p){
        resolveFloodgate();
        if(floodgateCheck!=null){
            try{
                return (boolean)floodgateCheck.invoke(floodgate,p.getUniqueId());
            }catch(Throwable ignored){}
        }
        return p.getUniqueId().getMostSignificantBits()==0;
    }

    /** Résolu une seule fois, sous verrou : plusieurs threads peuvent demander en même temps. */
    private synchronized void resolveFloodgate(){
        if(!floodgateResolved){
            floodgateResolved=true;
            if(plugin.getProxy().getPluginManager().getPlugin("floodgate")!=null){
                try{
                    final Class<?> c=Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                    floodgate=c.getMethod("getInstance").invoke(null);
                    floodgateCheck=c.getMethod("isFloodgatePlayer",UUID.class);
                }catch(Throwable ignored){}
            }
        }
    }
}
