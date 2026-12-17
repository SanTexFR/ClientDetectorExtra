package santexfr.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.CommonServices;
import santexfr.common.HistoryService;
import santexfr.common.Platform;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.ExecutionException;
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

    /** Travaux bloquants (base de données, HTTP) : séparés des minuteries pour ne pas les retarder. */
    private final ExecutorService asyncPool=Executors.newCachedThreadPool(r->{
        final Thread t=new Thread(r,"ClientDetectorExtra-Async");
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
        PayloadTypeRegistry.serverboundPlay().register(ProxyPayload.TYPE,ProxyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ProxyPayload.TYPE,(payload,context)->FabricDetector.onProxyMessage(context.player(),payload.data()));
        FabricDetector.register(this);
        //Classe chargée seulement si Text Placeholder API est installé
        if(FabricLoader.getInstance().isModLoaded("placeholder-api")){
            FabricPlaceholders.register();
            logger.info("Text Placeholder API détecté, placeholders enregistrés.");
        }
        CommandRegistrationCallback.EVENT.register((dispatcher,context,selection)->FabricCommand.register(dispatcher,this));
        ServerLifecycleEvents.SERVER_STARTED.register(s->server=s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{
            server=null;
            CommonServices.stop();
            HistoryService.stop();
        });
        if(config().getBoolean("check-for-update",true))scheduler.scheduleAtFixedRate(()->asyncPool.execute(this::checkUpdate),10,6*3600,TimeUnit.SECONDS);
        logger.info("ClientDetectorExtra "+version()+" activé sur Fabric ("+settings.rules.size()+" règle(s)).");
    }

    private void checkUpdate(){
        try{
            final String latest=UpdateChecker.check(version());
            if(latest==null)return;
            for(final String line:messages.rawList("update-console"))
                logger.warning(messages.strip(line.replace("%current%",version()).replace("%latest%",latest).replace("%url%",UpdateChecker.releaseUrl())));
            runSync(()->{
                final MinecraftServer s=server;
                if(s!=null)for(final ServerPlayer p:s.getPlayerList().getPlayers())notifyUpdate(p);
            });
        }catch(Exception ex){
            logger.warning("Update check failed: "+ex.getMessage());
        }
    }

    /** Prévient un admin si une mise à jour est disponible. */
    void notifyUpdate(@NotNull ServerPlayer p){
        final String latest=UpdateChecker.latestAvailable();
        if(latest!=null&&FabricPermissions.has(p,adminPermission(),true))
            p.sendSystemMessage(messages.get("update-ingame",true,"%current%",version(),"%latest%",latest,"%url%",UpdateChecker.releaseUrl()));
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
            else{
                try(InputStream defaults=getClass().getClassLoader().getResourceAsStream("fabric-config.yml")){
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
        asyncPool.execute(task);
    }

    /** Lu sur le thread du serveur (la liste des joueurs n'est pas faite pour être lue ailleurs), 2 s au plus. */
    @Override
    public @NotNull List<PlayerInfo> onlinePlayers(){
        final MinecraftServer s=server;
        if(s==null)return List.of();
        try{
            return s.submit(()->{
                final List<PlayerInfo> list=new ArrayList<>();
                for(final ServerPlayer p:s.getPlayerList().getPlayers())
                    list.add(new PlayerInfo(p.getUUID(),p.getPlainTextName(),FabricDetector.brand(p),FabricDetector.isBedrock(p),"local"));
                return list;
            }).get(2,TimeUnit.SECONDS);
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            return List.of();
        }catch(ExecutionException|TimeoutException e){
            return List.of();
        }
    }

    @Override
    public void sweep(@NotNull Set<UUID> online){
        FabricDetector.sweep(online);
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
