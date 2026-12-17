package santexfr.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import org.bstats.velocity.Metrics;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.CommonServices;
import santexfr.common.HistoryService;
import santexfr.common.Platform;
import santexfr.common.ProxyProtocol;
import santexfr.common.Settings;
import santexfr.common.UpdateChecker;
import santexfr.common.YamlConfigSource;
import santexfr.common.YamlConfigUpdater;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * ClientDetectorExtra pour Velocity : détecte brand et canaux au niveau du proxy, applique les règles
 * à tout le réseau, et applique les bans demandés par les serveurs Paper (blacklist.ban.plugin: proxy).
 */
@Plugin(id="clientdetectorextra",name="ClientDetectorExtra",version=BuildInfo.VERSION,
        description="Client & mod detection for your whole network",authors={"SantexFR"},
        url="https://github.com/SanTexFR/ClientDetectorExtra")
public final class ClientDetectorVelocity implements Platform{
    public static final MinecraftChannelIdentifier CHANNEL=MinecraftChannelIdentifier.from(ProxyProtocol.CHANNEL);
    /**
     * Enregistré pour que Velocity nous transmette (PluginMessageEvent) les canaux déclarés pendant la phase de
     * configuration, où il ne déclenche pas PlayerChannelRegisterEvent. Le message est toujours relayé au serveur.
     */
    public static final MinecraftChannelIdentifier REGISTER=MinecraftChannelIdentifier.forDefaultNamespace("register");

    private final ProxyServer proxy;
    private final Path dataDirectory;
    //Velocity redirige java.util.logging vers sa console (log4j), utilisé aussi par le code commun
    private final Logger logger=Logger.getLogger("ClientDetectorExtra");

    private volatile Settings settings;
    private volatile Map<?,?> rawConfig=Map.of();
    private final VelocityMessages messages=new VelocityMessages(this);
    private volatile VelocityDetector detector;

    /** Identifiant bStats de la version Velocity (bstats.org). */
    private static final int BSTATS_ID=36103;

    private final Metrics.Factory metricsFactory;

    @Inject
    public ClientDetectorVelocity(ProxyServer proxy,@DataDirectory Path dataDirectory,Metrics.Factory metricsFactory){
        this.proxy=proxy;
        this.dataDirectory=dataDirectory;
        this.metricsFactory=metricsFactory;
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent e){
        Platform.set(this);
        reload();

        proxy.getChannelRegistrar().register(CHANNEL,REGISTER);
        detector=new VelocityDetector(this);
        proxy.getEventManager().register(this,detector);

        final CommandMeta meta=proxy.getCommandManager().metaBuilder("cdetectv").aliases("clientdetectorv").plugin(this).build();
        proxy.getCommandManager().register(meta,new VelocityCommand(this));
        if(config().getBoolean("check-for-update",true)){
            proxy.getScheduler().buildTask(this,this::checkUpdate).repeat(6,TimeUnit.HOURS).schedule();
        }
        if(BSTATS_ID>0)metricsFactory.make(this,BSTATS_ID);
        logger.info("ClientDetectorExtra "+BuildInfo.VERSION+" activé sur Velocity ("+settings.rules.size()+" règle(s)).");
    }

    /** Prévient les admins d'une mise à jour à leur connexion. */
    @Subscribe
    public void onPostLogin(PostLoginEvent e){
        final Player player=e.getPlayer();
        //Un client qui n'envoie aucun brand ne doit pas échapper aux règles
        runLater(()->{
            if(player.isActive())detector.onNoBrand(player);
        },10_000L);
        final String latest=UpdateChecker.latestAvailable();
        if(latest!=null&&e.getPlayer().hasPermission(adminPermission()))
            e.getPlayer().sendMessage(messages.get("update-ingame",true,"%current%",BuildInfo.VERSION,"%latest%",latest,"%url%",UpdateChecker.releaseUrl()));
    }

    private void checkUpdate(){
        try{
            final String latest=UpdateChecker.check(BuildInfo.VERSION);
            if(latest==null)return;
            for(final String line:messages.rawList("update-console"))
                logger.warning(messages.strip(line.replace("%current%",BuildInfo.VERSION).replace("%latest%",latest).replace("%url%",UpdateChecker.releaseUrl())));
            for(final Player p:proxy.getAllPlayers())
                if(p.hasPermission(adminPermission()))
                    p.sendMessage(messages.get("update-ingame",true,"%current%",BuildInfo.VERSION,"%latest%",latest,"%url%",UpdateChecker.releaseUrl()));
        }catch(Exception ex){
            logger.warning("Update check failed: "+ex.getMessage());
        }
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent e){
        proxy.getChannelRegistrar().unregister(CHANNEL,REGISTER);
        CommonServices.stop();
        HistoryService.stop();
    }

    /** Recharge config.yml et les fichiers de langue. */
    public void reload(){
        try{
            Files.createDirectories(dataDirectory);
            final File file=dataDirectory.resolve("config.yml").toFile();
            //Nom distinct dans le jar : le jar universel contient aussi le config.yml de Paper
            if(!file.exists())copyResource("velocity-config.yml",file);
            else{
                try(InputStream defaults=getClass().getClassLoader().getResourceAsStream("velocity-config.yml")){
                    if(defaults!=null){
                        final List<String> added=YamlConfigUpdater.update(file,defaults);
                        if(!added.isEmpty())logger.info("config.yml mis à jour : "+added.size()+" nouvelle(s) option(s) ajoutée(s) "+added+". Ancienne version : config.old.yml");
                    }
                }
            }
            try(Reader reader=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
                final Object loaded=new Yaml().load(reader);
                rawConfig=loaded instanceof Map<?,?> m?m:Map.of();
            }
        }catch(IOException|RuntimeException ex){
            logger.warning("Impossible de lire config.yml : "+ex.getMessage());
        }
        settings=new Settings(new YamlConfigSource(rawConfig));
        messages.load(new YamlConfigSource(rawConfig).getString("language","fr"));
        HistoryService.start();
        CommonServices.start();
    }

    /** Copie un fichier par défaut du jar. */
    void copyResource(@NotNull String resource,@NotNull File target)throws IOException{
        try(InputStream in=getClass().getClassLoader().getResourceAsStream(resource)){
            if(in==null)throw new IOException("ressource manquante : "+resource);
            Files.createDirectories(target.toPath().getParent());
            Files.copy(in,target.toPath());
        }
    }

    /** Valeur brute de la config (pour les options propres à Velocity). */
    public @NotNull YamlConfigSource config(){
        return new YamlConfigSource(rawConfig);
    }

    public @NotNull ProxyServer proxy(){
        return proxy;
    }

    public @NotNull VelocityDetector detector(){
        return detector;
    }

    public @NotNull VelocityMessages messages(){
        return messages;
    }

    public @NotNull String adminPermission(){
        final String perm=config().getString("permission","clientdetector.admin");
        return perm==null?"clientdetector.admin":perm;
    }

    //PLATFORM
    @Override
    public @NotNull Logger logger(){
        return logger;
    }

    @Override
    public @NotNull File dataFolder(){
        return dataDirectory.toFile();
    }

    @Override
    public @NotNull Settings settings(){
        return settings;
    }

    @Override
    public void runAsync(@NotNull Runnable task){
        proxy.getScheduler().buildTask(this,task).schedule();
    }

    /** Exécute une tâche après un délai. */
    public void runLater(@NotNull Runnable task,long delayMillis){
        proxy.getScheduler().buildTask(this,task).delay(delayMillis,TimeUnit.MILLISECONDS).schedule();
    }

    @Override
    public @NotNull List<PlayerInfo> onlinePlayers(){
        final VelocityDetector d=detector;
        if(d==null)return List.of();
        final List<PlayerInfo> list=new ArrayList<>();
        for(final Player p:proxy.getAllPlayers()){
            final String server=p.getCurrentServer().map(c->c.getServerInfo().getName()).orElse("-");
            list.add(new PlayerInfo(p.getUniqueId(),p.getUsername(),d.brand(p),d.isBedrock(p),server));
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
