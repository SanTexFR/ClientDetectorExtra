package santexfr;

import santexfr.common.CommonServices;
import santexfr.common.HistoryViews;
import santexfr.common.Platform;
import santexfr.common.Settings;
import santexfr.internal.BukkitConfigSource;
import com.cjcrafter.foliascheduler.FoliaCompatibility;
import com.cjcrafter.foliascheduler.ServerImplementation;
import com.cjcrafter.foliascheduler.TaskImplementation;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bstats.bukkit.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.api.ClientDetectorAPI;
import santexfr.internal.BrandMessageListener;
import santexfr.internal.ClientDetectorProvider;
import santexfr.internal.ClientPlaceholders;
import santexfr.common.HistoryManager;
import santexfr.internal.ModChannelListener;
import santexfr.internal.SignProbe;
import santexfr.utils.ConfigUpdater;
import santexfr.utils.ProxyBridge;
import santexfr.utils.RuleMigrator;
import santexfr.common.DiscordWebhook;

import java.io.File;
import java.util.logging.Logger;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class ClientDetectorExtra extends JavaPlugin implements Platform{
    /** Fichiers de langue fournis dans le jar. */
    public static final String[] LANGUAGES={"fr","en","es","de","pt"};

    //VARIABLES(INSTANCES)
    private static ServerImplementation serverImplementation;

    private static ClientDetectorExtra instance;
    private static ClientDetectorAPI api;

    //VARIABLES(CONFIG)
    private boolean checkForUpdate;
    private boolean notifyConsole;
    private boolean notifyAdmin;
    private String adminPermission;
    private String cachedPrefix;

    private boolean webhookEnabled;
    private String webhookUrl;
    private boolean webhookAllClients;
    private boolean webhookAlertBedrock;
    private List<String>webhookAlertBrands;
    private boolean webhookAlertChange;
    private boolean webhookEmbed;
    private Settings settings;
    private NamespacedKey alertsKey;

    private volatile HistoryManager historyManager;
    private TaskImplementation<?> flushTask;

    private final@NotNull ConcurrentHashMap<@NotNull String,@NotNull String>msgCache=new ConcurrentHashMap<>();
    private final@NotNull ConcurrentHashMap<@NotNull String,@NotNull String>rawMiniCache=new ConcurrentHashMap<>();
    /** Messages MiniMessage bruts sans préfixe (et listes), pour les réponses communes (/cdetect why). */
    private final@NotNull ConcurrentHashMap<@NotNull String,@NotNull String>miniCache=new ConcurrentHashMap<>();
    private final@NotNull ConcurrentHashMap<@NotNull String,@NotNull List<@NotNull String>>miniListCache=new ConcurrentHashMap<>();
    private final@NotNull ConcurrentHashMap<@NotNull String,@NotNull List<@NotNull String>>listMsgCache=new ConcurrentHashMap<>();

    //METHODS(INSTANCES)
    @Override
    public void onEnable(){
        instance=this;
        Platform.set(this);
        alertsKey=new NamespacedKey(this,"alerts_off");
        api=new ClientDetectorProvider();

        serverImplementation=new FoliaCompatibility(this).getServerImplementation();

        saveDefaultConfig();
        loadConfiguration();

        final var command=getCommand("clientdetector");
        if(command!=null){
            command.setExecutor(new ClientCommand());
            command.setTabCompleter(new ClientTabCompleter());
        }

        getServer().getPluginManager().registerEvents(new DetectorManager(),this);
        getServer().getPluginManager().registerEvents(new ClientMenu(),this);
        getServer().getMessenger().registerIncomingPluginChannel(this,"minecraft:brand",new BrandMessageListener());
        getServer().getPluginManager().registerEvents(new ModChannelListener(),this);
        ProxyBridge.register(this);
        if(SignProbe.isSupported()){
            final SignProbe probe=new SignProbe();
            getServer().getPluginManager().registerEvents(probe,this);
            probe.registerAnticheatHooks(this);
        }
        else getLogger().info("Sonde par panneau indisponible (Paper 1.21.4+ requis).");

        startHistory();
        CommonServices.start();

        if(getServer().getPluginManager().getPlugin("PlaceholderAPI")!=null){
            new ClientPlaceholders(this).register();
            getLogger().info("PlaceholderAPI détecté, placeholders enregistrés.");
        }

        final Metrics metrics=new Metrics(this,30634);

        //UPDATER
        if(checkForUpdate)Updater.checkForUpdates();
    }

    @Override
    public void onDisable(){
        msgCache.clear();
        CommonServices.stop();
        stopHistory();
    }

    /** Ouvre l'historique (SQLite/MySQL) si activé, avec l'écriture groupée et le nettoyage. */
    private void startHistory(){
        if(!settings.historyEnabled)return;
        //Connexion à la base hors du thread du serveur (jusqu'à 5 s si MySQL ne répond pas)
        getServerImplementation().async().runNow(()->{
            final HistoryManager hm=new HistoryManager(this);
            if(!hm.init())return;
            historyManager=hm;
            //Écritures groupées : la file d'attente est vidée toutes les 3 secondes
            flushTask=getServerImplementation().async().runAtFixedRate(hm::flush,60L,60L);
            startRetention(hm);
        });
    }

    private void startRetention(@NotNull HistoryManager hm){
        if(settings.historyRetentionDays>0){
            final int days=settings.historyRetentionDays;
            getServerImplementation().async().runNow(()->{
                final int removed=hm.purge(System.currentTimeMillis()-days*86_400_000L);
                if(removed>0)getLogger().info("Historique : "+removed+" entrée(s) de plus de "+days+" jours supprimée(s).");
            });
        }
    }

    private void stopHistory(){
        if(flushTask!=null){
            flushTask.cancel();
            flushTask=null;
        }
        if(historyManager!=null){
            final HistoryManager old=historyManager;
            historyManager=null;
            old.close();
        }
    }

    /** /cdetect reload : config, langues, et reconnexion de l'historique (changement SQLite/MySQL, activation...). */
    public void reloadAll(){
        loadConfiguration();
        stopHistory();
        startHistory();
        CommonServices.start();
    }

    public@Nullable HistoryManager getHistoryManager(){
        return historyManager;
    }

    //METHODS(STATICS)
    public static@NotNull ClientDetectorExtra getInstance(){
        return instance;
    }
    public static ServerImplementation getServerImplementation(){
        return serverImplementation;
    }

    //METHODS(CONFIG)
    public void loadConfiguration(){
        RuleMigrator.migrate(this);
        ConfigUpdater.update(this);
        reloadConfig();
        this.settings=new Settings(new BukkitConfigSource(getConfig()));
        this.checkForUpdate=getConfig().getBoolean("check-for-update",true);
        this.notifyConsole=getConfig().getBoolean("notify-console",true);
        this.notifyAdmin=getConfig().getBoolean("notify-admin",true);
        this.adminPermission=getConfig().getString("permission","clientdetector.admin");

        msgCache.clear();
        listMsgCache.clear();
        rawMiniCache.clear();
        miniCache.clear();
        miniListCache.clear();

        //LANG
        final String lang=getConfig().getString("language","fr").toLowerCase();
        for(final String l:LANGUAGES){
            if(!new File(getDataFolder(),"lang/"+l+".yml").exists())saveResource("lang/"+l+".yml",false);
        }
        File langFile=new File(getDataFolder(),"lang/"+lang+".yml");
        if(!langFile.exists()){
            getLogger().warning("Langue introuvable : "+lang+", utilisation de fr.");
            langFile=new File(getDataFolder(),"lang/fr.yml");
        }
        final YamlConfiguration langCfg=YamlConfiguration.loadConfiguration(langFile);
        final InputStream def=getResource("lang/"+(List.of(LANGUAGES).contains(lang)?lang:"fr")+".yml");
        if(def!=null)langCfg.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(def,StandardCharsets.UTF_8)));

        final Map<String,Object>raw=new LinkedHashMap<>();
        //Clés par défaut (jar) d'abord, pour qu'un vieux fichier de langue reçoive les nouvelles clés
        if(langCfg.getDefaults()!=null){
            final ConfigurationSection defSection=langCfg.getDefaults().getConfigurationSection("messages");
            if(defSection!=null)for(final String k:defSection.getKeys(false))raw.put(k,defSection.get(k));
        }
        final ConfigurationSection langSection=langCfg.getConfigurationSection("messages");
        if(langSection!=null)for(final String k:langSection.getKeys(false))raw.put(k,langSection.get(k));
        final ConfigurationSection legacy=getConfig().getConfigurationSection("messages");
        if(legacy!=null)for(final String k:legacy.getKeys(false))raw.put(k,legacy.get(k));

        final String prefix=String.valueOf(raw.getOrDefault("prefix",""));
        miniCache.put("prefix",prefix);
        this.cachedPrefix=color(prefix);

        for(final Map.Entry<String,Object>en:raw.entrySet()){
            final String key=en.getKey();
            if(key.equals("prefix"))continue;
            if(key.startsWith("webhook-")){
                msgCache.put(key,String.valueOf(en.getValue()));
                continue;
            }
            if(en.getValue() instanceof List<?> list){
                miniListCache.put(key,list.stream().map(String::valueOf).collect(Collectors.toList()));
                listMsgCache.put(key,list.stream().map(o->color(String.valueOf(o))).collect(Collectors.toList()));
                continue;
            }
            final String rawMsg=String.valueOf(en.getValue());
            rawMiniCache.put(key,prefix+rawMsg);
            miniCache.put(key,rawMsg);
            msgCache.put(key,color(rawMsg));
            msgCache.put(key+"_prefixed",color(prefix+rawMsg));
        }

        final ConfigurationSection webhookSection=getConfig().getConfigurationSection("webhooks");
        if(webhookSection==null)return;

        this.webhookEnabled=webhookSection.getBoolean("enabled",false);
        this.webhookUrl=webhookSection.getString("url","");
        this.webhookAllClients=webhookSection.getBoolean("all-clients",false);
        this.webhookAlertBedrock=webhookSection.getBoolean("alert-bedrock",false);
        this.webhookAlertBrands=webhookSection.getStringList("alert-brands");

        this.webhookAlertChange=webhookSection.getBoolean("alert-client-change",true);
        this.webhookEmbed=webhookSection.getBoolean("embed.enabled",true);
        final String legacyWebhookMsg=webhookSection.getString("message");
        if(legacyWebhookMsg!=null)msgCache.put("webhook-message",legacyWebhookMsg);
    }

    private@NotNull String color(@NotNull String text){
        if(text.isEmpty())return"";

        try {
            return LegacyComponentSerializer.legacySection().serialize(
                    MiniMessage.miniMessage().deserialize(text)
            );
        }catch(Exception e){
            getLogger().warning("Erreur de format MiniMessage dans la config : "+text);
            return text;
        }
    }
    
    //API
    public boolean isWebhookEnabled(){
        return webhookEnabled;
    }
    public String getWebhookUrl(){
        return webhookUrl;
    }
    public boolean isWebhookAllClients(){
        return webhookAllClients;
    }
    public boolean isWebhookAlertBedrock(){
        return webhookAlertBedrock;
    }
    public List<String>getWebhookAlertBrands(){
        return webhookAlertBrands;
    }


    public boolean isWebhookAlertChange(){
        return webhookAlertChange;
    }

    //PLATFORM (code commun)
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
        getServerImplementation().async().runNow(task);
    }

    @Override
    public @NotNull String baseBrand(@NotNull String rawBrand){
        return getApi().getBaseBrand(rawBrand);
    }

    @Override
    public @NotNull List<PlayerInfo> onlinePlayers(){
        final List<PlayerInfo> list=new ArrayList<>();
        try{
            for(final Player p:new ArrayList<>(Bukkit.getOnlinePlayers())){
                final String brand=DetectorManager.getBrandOf(p);
                list.add(new PlayerInfo(p.getUniqueId(),p.getName(),brand==null?"?":brand,getApi().isBedrock(p),"local"));
            }
        }catch(RuntimeException e){
            //Liste modifiée pendant la lecture : la prochaine fois
            return List.of();
        }
        return list;
    }

    @Override
    public void sweep(@NotNull Set<UUID> online){
        DetectorManager.sweep(online);
        ModChannelListener.sweep(online);
    }

    @Override
    public @Nullable HistoryManager history(){
        return historyManager;
    }

    @Override
    public @NotNull String plainMessage(@NotNull String key){
        return getRawMessage(key).replaceAll("§[0-9a-fk-orx]","");
    }

    /**
     * Le joueur échappe à cette vérification : permission bypass, ou admin quand blacklist.admins-bypass est activé.
     * @param bypassPermission clientdetector.bypass.blacklist ou clientdetector.bypass.probe
     */
    public boolean bypasses(@NotNull Player p,@NotNull String bypassPermission){
        return p.hasPermission(bypassPermission)||(settings.adminsBypass&&p.hasPermission(adminPermission));
    }

    /** Accès MiniMessage brut aux messages, pour les réponses communes. */
    public @NotNull HistoryViews.Messages miniMessages(){
        return new HistoryViews.Messages(){
            @Override
            public @NotNull String raw(@NotNull String key){
                return miniCache.getOrDefault(key,"<red>Missing msg: "+key);
            }

            @Override
            public @NotNull List<String> rawList(@NotNull String key){
                return miniListCache.getOrDefault(key,List.of("<red>Missing list: "+key));
            }
        };
    }

    /** Affiche des lignes communes (modèle MiniMessage + placeholders échappés). */
    public void sendLines(@NotNull CommandSender s,@NotNull List<HistoryViews.Line> lines){
        for(final HistoryViews.Line line:lines){
            String raw=line.raw();
            final String[] ph=line.placeholders();
            for(int i=0;i+1<ph.length;i+=2)raw=raw.replace(ph[i],MiniMessage.miniMessage().escapeTags(ph[i+1]));
            s.sendMessage(MiniMessage.miniMessage().deserialize(raw));
        }
    }

    /** Log détaillé, seulement si "debug: true" dans la config. */
    @Override
    public void debug(@NotNull String message){
        if(settings!=null&&settings.debug)getLogger().info("[DEBUG] "+message);
    }

    public@NotNull Settings getSettings(){
        return settings;
    }

    public boolean isWebhookEmbed(){
        return webhookEmbed;
    }

    /** Couleur d'embed configurée (webhooks.embed.colors.<type>). */
    public int getEmbedColor(@NotNull String type,int def){
        return DiscordWebhook.color(getConfig().getString("webhooks.embed.colors."+type),def);
    }

    /** true si l'admin reçoit les alertes (désactivables avec /cdetect alerts, sauvegardé sur le joueur). */
    public boolean hasAlerts(@NotNull Player p){
        return !p.getPersistentDataContainer().has(alertsKey,PersistentDataType.BYTE);
    }

    /** Active/désactive les alertes d'un admin et renvoie le nouvel état. */
    public boolean toggleAlerts(@NotNull Player p){
        if(hasAlerts(p)){
            p.getPersistentDataContainer().set(alertsKey,PersistentDataType.BYTE,(byte)1);
            return false;
        }
        p.getPersistentDataContainer().remove(alertsKey);
        return true;
    }

    public@NotNull String yesNo(boolean b){
        return getRawMessage(b?"bool-yes":"bool-no");
    }

    /** Envoie un message (préfixé) à tous les admins et éventuellement à la console. */
    public void broadcastAdmins(@NotNull String message){
        broadcastAdmins(message,true);
    }

    /**
     * @param forward true : l'alerte est aussi envoyée au proxy pour le staff des autres serveurs (network.enabled)
     */
    public void broadcastAdmins(@NotNull String message,boolean forward){
        if(forward&&getConfig().getBoolean("network.enabled",false))ProxyBridge.sendAlert(message);
        getServerImplementation().global().run(()->{
            if(notifyAdmin)for(final Player p:getServer().getOnlinePlayers())
                if(p.hasPermission(adminPermission)&&hasAlerts(p))p.sendMessage(message);
            if(notifyConsole)getServer().getConsoleSender().sendMessage(message);
        });
    }

    /** Message préfixé en Component (garde les click/hover MiniMessage). */
    public@NotNull Component getComponent(@NotNull String key,@NotNull Map<String,String>placeholders){
        String raw=rawMiniCache.getOrDefault(key,"<red>Missing msg: "+key);
        for(final Map.Entry<String,String>e:placeholders.entrySet())
            raw=raw.replace(e.getKey(),MiniMessage.miniMessage().escapeTags(e.getValue()));
        return MiniMessage.miniMessage().deserialize(raw);
    }

    public@NotNull String getMessage(@NotNull String key){
        return msgCache.getOrDefault(key+"_prefixed","§cMissing msg: "+key);
    }
    public@NotNull String getRawMessage(@NotNull String key){
        return msgCache.getOrDefault(key,"§cMissing msg: "+key);
    }

    public@NotNull List<String>getMessageList(@NotNull String key){
        return listMsgCache.getOrDefault(key,Collections.singletonList("§cMissing list: "+key));
    }

    public@NotNull String getPrefix(){
        return this.cachedPrefix;
    }

    public boolean isNotifyConsole(){
        return this.notifyConsole;
    }
    public boolean isNotifyAdmin(){
        return this.notifyAdmin;
    }
    public@NotNull String getAdminPermission(){
        return this.adminPermission;
    }

    //METHODS(API)
    public static@NotNull ClientDetectorAPI getApi() {
        if(api==null)throw new IllegalStateException("ClientDetectorAPI isn't fully loaded!");
        return api;
    }
}