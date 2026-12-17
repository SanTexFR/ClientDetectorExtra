package santexfr.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.Platform;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * ClientDetectorExtra pour Fabric (mod serveur) : brand, canaux, règles, alertes et sanctions.
 * Derrière un proxy Velocity, les bans peuvent être confiés au proxy (blacklist.ban.plugin: proxy).
 */
public final class ClientDetectorFabric implements ModInitializer,Platform{
    private static ClientDetectorFabric instance;

    private final Logger logger=Logger.getLogger("ClientDetectorExtra");
    private final Path dataDirectory=FabricLoader.getInstance().getConfigDir().resolve("clientdetectorextra");
    private final FabricMessages messages=new FabricMessages(this);
    private final ScheduledExecutorService scheduler=Executors.newSingleThreadScheduledExecutor(r->{
        final Thread t=new Thread(r,"ClientDetectorExtra");
        t.setDaemon(true);
        return t;
    });

    private volatile Settings settings;
    private volatile Map<?,?> rawConfig=Map.of();
    private volatile @Nullable MinecraftServer server;

    @Override
    public void onInitialize(){
        instance=this;
        logger.setUseParentHandlers(false);
        logger.addHandler(new Slf4jHandler("ClientDetectorExtra"));
        Platform.set(this);
        reload();

        PayloadTypeRegistry.clientboundPlay().register(ProxyPayload.TYPE,ProxyPayload.CODEC);
        FabricDetector.register(this);
        CommandRegistrationCallback.EVENT.register((dispatcher,context,selection)->FabricCommand.register(dispatcher,this));
        ServerLifecycleEvents.SERVER_STARTED.register(s->server=s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s->server=null);
        logger.info("ClientDetectorExtra "+version()+" activé sur Fabric ("+settings.rules.size()+" règle(s)).");
    }

    public static @NotNull ClientDetectorFabric get(){
        return instance;
    }

    /** Recharge config.yml et les fichiers de langue (config/clientdetectorextra/). */
    public void reload(){
        try{
            Files.createDirectories(dataDirectory);
            final File file=dataDirectory.resolve("config.yml").toFile();
            //Nom distinct dans le jar : le jar universel contient aussi les configs Paper et Velocity
            if(!file.exists())copyResource("fabric-config.yml",file);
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

    void copyResource(@NotNull String resource,@NotNull File target)throws IOException{
        try(InputStream in=getClass().getClassLoader().getResourceAsStream(resource)){
            if(in==null)throw new IOException("ressource manquante : "+resource);
            Files.createDirectories(target.toPath().getParent());
            Files.copy(in,target.toPath());
        }
    }

    public @NotNull String version(){
        return FabricLoader.getInstance().getModContainer("clientdetectorextra")
                .map(c->c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    public @NotNull YamlConfigSource config(){
        return new YamlConfigSource(rawConfig);
    }

    public @NotNull FabricMessages messages(){
        return messages;
    }

    public @Nullable MinecraftServer server(){
        return server;
    }

    public @NotNull String adminPermission(){
        final String perm=config().getString("permission","clientdetector.admin");
        return perm==null?"clientdetector.admin":perm;
    }

    /** Exécute une tâche sur le thread du serveur. */
    public void runSync(@NotNull Runnable task){
        final MinecraftServer s=server;
        if(s!=null)s.execute(task);
    }

    /** Exécute une tâche sur le thread du serveur après un délai. */
    public void runLater(@NotNull Runnable task,long delayMillis){
        scheduler.schedule(()->runSync(task),delayMillis,TimeUnit.MILLISECONDS);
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
        scheduler.execute(task);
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
