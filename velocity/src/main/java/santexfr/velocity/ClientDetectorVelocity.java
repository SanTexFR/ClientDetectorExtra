package santexfr.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.Platform;
import santexfr.common.ProxyProtocol;
import santexfr.common.Settings;
import santexfr.common.YamlConfigSource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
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

    private final ProxyServer proxy;
    private final Path dataDirectory;
    //Velocity redirige java.util.logging vers sa console (log4j), utilisé aussi par le code commun
    private final Logger logger=Logger.getLogger("ClientDetectorExtra");

    private volatile Settings settings;
    private volatile Map<?,?> rawConfig=Map.of();
    private final VelocityMessages messages=new VelocityMessages(this);
    private VelocityDetector detector;

    @Inject
    public ClientDetectorVelocity(ProxyServer proxy,@DataDirectory Path dataDirectory){
        this.proxy=proxy;
        this.dataDirectory=dataDirectory;
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent e){
        Platform.set(this);
        reload();

        proxy.getChannelRegistrar().register(CHANNEL);
        detector=new VelocityDetector(this);
        proxy.getEventManager().register(this,detector);

        final CommandMeta meta=proxy.getCommandManager().metaBuilder("cdetectv").aliases("clientdetectorv").plugin(this).build();
        proxy.getCommandManager().register(meta,new VelocityCommand(this));
        logger.info("ClientDetectorExtra "+BuildInfo.VERSION+" activé sur Velocity ("+settings.rules.size()+" règle(s)).");
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent e){
        proxy.getChannelRegistrar().unregister(CHANNEL);
    }

    /** Recharge config.yml et les fichiers de langue. */
    public void reload(){
        try{
            Files.createDirectories(dataDirectory);
            final File file=dataDirectory.resolve("config.yml").toFile();
            //Nom distinct dans le jar : le jar universel contient aussi le config.yml de Paper
            if(!file.exists())copyResource("velocity-config.yml",file);
            try(Reader reader=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
                final Object loaded=new Yaml().load(reader);
                rawConfig=loaded instanceof Map<?,?> m?m:Map.of();
            }
        }catch(IOException|RuntimeException ex){
            logger.warning("Impossible de lire config.yml : "+ex.getMessage());
        }
        settings=new Settings(new YamlConfigSource(rawConfig));
        messages.load(new YamlConfigSource(rawConfig).getString("language","fr"));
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
    public @NotNull String baseBrand(@NotNull String rawBrand){
        final String lower=rawBrand.toLowerCase();
        for(final Map.Entry<String,String> alias:settings.brandAliases.entrySet()){
            if(lower.contains(alias.getKey()))return alias.getValue();
        }
        return rawBrand.split(":")[0];
    }
}
