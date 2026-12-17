package santexfr.bungee;

import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import org.bstats.bungeecord.Metrics;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.*;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * ClientDetectorExtra pour BungeeCord / Waterfall : même fonctionnement que la version Velocity
 * (détection au niveau du proxy, règles, sanctions, relais des bans et des alertes, verdict partagé).
 */
public final class ClientDetectorBungee extends Plugin implements Platform,Listener{
    /** Identifiant bStats de la version BungeeCord (bstats.org). */
    private static final int BSTATS_ID=36104;

    private volatile Settings settings;
    private volatile Map<?,?> rawConfig=Map.of();
    private final BungeeMessages messages=new BungeeMessages(this);
    private volatile BungeeDetector detector;

    @Override
    public void onEnable(){
        Platform.set(this);
        reload();
        getProxy().registerChannel(ProxyProtocol.CHANNEL);
        detector=new BungeeDetector(this);
        getProxy().getPluginManager().registerListener(this,detector);
        getProxy().getPluginManager().registerListener(this,this);
        getProxy().getPluginManager().registerCommand(this,new BungeeCommand(this));
        if(config().getBoolean("check-for-update",true))
            getProxy().getScheduler().schedule(this,this::checkUpdate,10,6*3600,TimeUnit.SECONDS);
        if(BSTATS_ID>0)new Metrics(this,BSTATS_ID);
        getLogger().info("ClientDetectorExtra "+getDescription().getVersion()+" activé sur BungeeCord ("+settings.rules.size()+" règle(s)).");
    }

    @Override
    public void onDisable(){
        getProxy().unregisterChannel(ProxyProtocol.CHANNEL);
        CommonServices.stop();
        HistoryService.stop();
    }

    /** Recharge config.yml, les langues et l'historique. */
    public void reload(){
        try{
            Files.createDirectories(getDataFolder().toPath());
            final File file=new File(getDataFolder(),"config.yml");
            //Nom distinct dans le jar : le jar universel contient aussi les configs des autres plateformes
            if(!file.exists())copyResource("bungee-config.yml",file);
            else{
                try(InputStream defaults=getResourceAsStream("bungee-config.yml")){
                    if(defaults!=null){
                        final List<String> added=YamlConfigUpdater.update(file,defaults);
                        if(!added.isEmpty())getLogger().info("config.yml mis à jour : "+added.size()+" nouvelle(s) option(s) ajoutée(s) "+added+". Ancienne version : config.old.yml");
                    }
                }
            }
            try(Reader reader=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
                final Object loaded=new Yaml().load(reader);
                rawConfig=loaded instanceof Map<?,?> m?m:Map.of();
            }
        }catch(IOException|RuntimeException ex){
            getLogger().warning("Impossible de lire config.yml : "+ex.getMessage());
        }
        settings=new Settings(new YamlConfigSource(rawConfig));
        messages.load(new YamlConfigSource(rawConfig).getString("language","fr"));
        HistoryService.start();
        CommonServices.start();
    }

    void copyResource(@NotNull String resource,@NotNull File target)throws IOException{
        try(InputStream in=getResourceAsStream(resource)){
            if(in==null)throw new IOException("ressource manquante : "+resource);
            Files.createDirectories(target.toPath().getParent());
            Files.copy(in,target.toPath());
        }
    }

    private void checkUpdate(){
        final String version=getDescription().getVersion();
        try{
            final String latest=UpdateChecker.check(version);
            if(latest==null)return;
            for(final String line:messages.rawList("update-console"))
                getLogger().warning(messages.strip(line.replace("%current%",version).replace("%latest%",latest).replace("%url%",UpdateChecker.releaseUrl())));
            for(final ProxiedPlayer p:getProxy().getPlayers())notifyUpdate(p);
        }catch(Exception ex){
            getLogger().warning("Update check failed: "+ex.getMessage());
        }
    }

    private void notifyUpdate(@NotNull ProxiedPlayer p){
        final String latest=UpdateChecker.latestAvailable();
        if(latest!=null&&p.hasPermission(adminPermission()))
            p.sendMessage(messages.get("update-ingame",true,"%current%",getDescription().getVersion(),"%latest%",latest,"%url%",UpdateChecker.releaseUrl()));
    }

    @EventHandler
    public void onPostLogin(PostLoginEvent e){
        notifyUpdate(e.getPlayer());
        final ProxiedPlayer player=e.getPlayer();
        //Un client qui n'envoie aucun brand ne doit pas échapper aux règles
        runLater(()->{
            if(player.isConnected())detector.onNoBrand(player);
        },10_000L);
    }

    public @NotNull YamlConfigSource config(){
        return new YamlConfigSource(rawConfig);
    }

    public @NotNull BungeeMessages messages(){
        return messages;
    }

    public @NotNull BungeeDetector detector(){
        return detector;
    }

    public @NotNull String adminPermission(){
        final String perm=config().getString("permission","clientdetector.admin");
        return perm==null?"clientdetector.admin":perm;
    }

    public void runLater(@NotNull Runnable task,long delayMillis){
        getProxy().getScheduler().schedule(this,task,delayMillis,TimeUnit.MILLISECONDS);
    }

    //PLATFORM
    @Override
    public @NotNull Logger logger(){
        return getLogger();
    }

    @Override
    public @NotNull File dataFolder(){
        return getDataFolder();
    }

    @Override
    public @NotNull Settings settings(){
        return settings;
    }

    @Override
    public void runAsync(@NotNull Runnable task){
        getProxy().getScheduler().runAsync(this,task);
    }

    @Override
    public @NotNull List<PlayerInfo> onlinePlayers(){
        final BungeeDetector d=detector;
        if(d==null)return List.of();
        final List<PlayerInfo> list=new ArrayList<>();
        for(final ProxiedPlayer p:getProxy().getPlayers()){
            final String server=p.getServer()==null?"-":p.getServer().getInfo().getName();
            list.add(new PlayerInfo(p.getUniqueId(),p.getName(),d.brand(p),d.isBedrock(p),server));
        }
        return list;
    }

    @Override
    public void sweep(@NotNull Set<UUID> online){
        if(detector!=null)detector.sweep(online);
    }

    @Override
    public @NotNull String plainMessage(@NotNull String key){
        return messages.plain(key);
    }

    @Override
    public @NotNull String baseBrand(@NotNull String rawBrand){
        final String lower=rawBrand.toLowerCase();
        for(final Map.Entry<String,String> alias:settings.brandAliases.entrySet()){
            if(lower.contains(alias.getKey()))return alias.getValue();
        }
        return rawBrand.split(":")[0];
    }
}
