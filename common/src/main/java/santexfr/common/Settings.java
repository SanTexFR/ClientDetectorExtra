package santexfr.common;

import org.jetbrains.annotations.NotNull;
import santexfr.common.rules.Rule;

import java.util.*;

/** Valeurs de config.yml lues une seule fois au chargement / reload, pour ne pas relire la config à chaque joueur. */
public final class Settings{
    public final boolean debug;

    //BAN
    /** auto, litebans, advancedban, vanilla ou custom */
    public final String banPlugin;
    public final String banDuration;
    public final String customBanCommand;
    public final String customTempBanCommand;

    //REPEAT OFFENDER (reconnexions après kick)
    public final boolean repeatEnabled;
    public final int repeatKicks;
    public final int repeatWithinMinutes;
    public final List<String> repeatActions;

    //RÈGLES
    /** Règles de détection, dans l'ordre de la config. */
    public final List<Rule> rules;
    /** Noms des règles ignorées car invalides (à signaler dans la console). */
    public final List<String> invalidRules=new ArrayList<>();

    //HISTORY
    public final boolean historyEnabled;
    public final boolean historyMysql;
    public final String mysqlHost;
    public final int mysqlPort;
    public final String mysqlDatabase;
    public final String mysqlUsername;
    public final String mysqlPassword;
    public final boolean mysqlSsl;
    public final int mysqlPoolSize;
    public final boolean historyAlertOnChange;
    public final int historyMaxShown;
    public final int historyRetentionDays;

    //MODS
    public final boolean modsEnabled;
    public final Set<String> modsIgnored;

    //BLACKLIST
    public final boolean blacklistEnabled;
    public final boolean observeOnly;
    /** Les admins (permission admin) échappent aux règles, sanctions et sondes, comme avec les permissions bypass. */
    public final boolean adminsBypass;
    public final int kickDelaySeconds;
    public final List<String> actions;

    //GRADUATED
    public final boolean graduatedEnabled;
    public final int graduatedWindowDays;
    /** Numéro d'infraction -> actions, trié. La dernière étape s'applique aux infractions suivantes. */
    public final TreeMap<Integer,List<String>> graduatedSteps;

    public final boolean alertUnknownClient;

    //DETECTION AVANCÉE
    public final boolean signProbeEnabled;
    public final int signProbeRecheckMinutes;
    public final boolean signProbeDoubleCheck;
    public final boolean probeOnAnticheatFlag;
    public final List<String> anticheatEvents;
    public final int anticheatCooldownMinutes;
    public final boolean alertUnknownNamespaces;
    /** espace de noms -> nom lisible du mod (mods légitimes connus) */
    public final Map<String,String> knownMods;
    public final int signProbeDelaySeconds;
    /** clé de traduction -> nom du mod affiché */
    public final LinkedHashMap<String,String> signProbeKeys;

    //WEBHOOKS
    public final boolean webhookAlertUnknown;
    public final String webhookMention;
    public final Set<String> webhookMentionOn;
    /** type d'alerte -> champs affichés dans l'embed */
    public final Map<String,List<String>> embedFields;
    public final boolean webhookAlertBlacklist;
    public final String embedAvatarUrl;

    //SCORE DE RISQUE
    public final boolean riskEnabled;
    public final int riskThreshold;
    public final VerdictStore.Level riskVerdict;
    public final boolean riskPunish;

    //SIGNATURES DISTANTES
    public final boolean signaturesEnabled;
    public final String signaturesUrl;
    public final int signaturesRefreshHours;

    //SONDE AUTOMATIQUE
    /** Sonde lancée quand un brand vanilla arrive avec des canaux, ou quand une règle MODS rend le joueur suspect. */
    public final boolean probeOnSuspiciousChannels;

    //RÉSUMÉ DISCORD
    public final boolean webhookEnabled;
    public final String webhookUrl;
    public final boolean summaryEnabled;
    /** true : chaque semaine, false : chaque jour */
    public final boolean summaryWeekly;
    public final int summaryHour;

    //TABLEAU DE BORD WEB
    public final boolean dashboardEnabled;
    public final String dashboardBind;
    public final int dashboardPort;
    public final String dashboardToken;
    public final boolean dashboardTls;
    /** Keystore PKCS12 fourni (ex : certificat Let's Encrypt converti) ; vide = certificat auto-signé créé par le plugin. */
    public final String dashboardKeystore;
    public final String dashboardKeystorePassword;

    //BRAND ALIASES (mot-clé en minuscules -> nom affiché), dans l'ordre de la config
    public final LinkedHashMap<String,String> brandAliases;

    public Settings(@NotNull ConfigSource c){
        debug=c.getBoolean("debug",false);

        banPlugin=c.getString("blacklist.ban.plugin","auto").toLowerCase();
        banDuration=c.getString("blacklist.ban.duration","");
        customBanCommand=c.getString("blacklist.ban.custom-command","ban %player% %reason%");
        customTempBanCommand=c.getString("blacklist.ban.custom-temp-command","tempban %player% %duration% %reason%");

        repeatEnabled=c.getBoolean("blacklist.repeat-offender.enabled",false);
        repeatKicks=Math.max(1,c.getInt("blacklist.repeat-offender.kicks",3));
        repeatWithinMinutes=Math.max(1,c.getInt("blacklist.repeat-offender.within-minutes",10));
        repeatActions=List.copyOf(c.getStringList("blacklist.repeat-offender.actions"));

        final List<Rule> parsed=new ArrayList<>();
        for(final Map<?,?> map:c.getMapList("rules")){
            final Rule rule=Rule.parse(map);
            if(rule!=null)parsed.add(rule);
            else invalidRules.add(String.valueOf(map.get("name")));
        }
        rules=List.copyOf(parsed);

        historyEnabled=c.getBoolean("history.enabled",true);
        historyMysql="mysql".equalsIgnoreCase(c.getString("history.storage","sqlite"));
        mysqlHost=c.getString("history.mysql.host","localhost");
        mysqlPort=c.getInt("history.mysql.port",3306);
        mysqlDatabase=c.getString("history.mysql.database","minecraft");
        mysqlUsername=c.getString("history.mysql.username","root");
        mysqlPassword=c.getString("history.mysql.password","");
        mysqlSsl=c.getBoolean("history.mysql.ssl",false);
        mysqlPoolSize=Math.max(1,c.getInt("history.mysql.pool-size",5));
        historyAlertOnChange=c.getBoolean("history.alert-on-change",true);
        historyMaxShown=Math.max(1,c.getInt("history.max-entries-shown",10));
        historyRetentionDays=c.getInt("history.retention-days",90);

        modsEnabled=c.getBoolean("mods.enabled",true);
        modsIgnored=lowerSet(c.getStringList("mods.ignored"));

        blacklistEnabled=c.getBoolean("blacklist.enabled",false);
        observeOnly=c.getBoolean("blacklist.observe-only",false);
        adminsBypass=c.getBoolean("blacklist.admins-bypass",false);
        kickDelaySeconds=Math.max(0,c.getInt("blacklist.kick-delay-seconds",0));
        actions=List.copyOf(c.getStringList("blacklist.actions"));

        graduatedEnabled=c.getBoolean("blacklist.graduated.enabled",false);
        graduatedWindowDays=Math.max(1,c.getInt("blacklist.graduated.window-days",30));
        graduatedSteps=new TreeMap<>();
        for(final String key:c.getKeys("blacklist.graduated.steps")){
            try{
                graduatedSteps.put(Integer.parseInt(key),List.copyOf(c.getStringList("blacklist.graduated.steps."+key)));
            }catch(NumberFormatException ignored){}
        }

        alertUnknownClient=c.getBoolean("history.alert-unknown-client",true);
        webhookAlertUnknown=c.getBoolean("webhooks.alert-unknown-client",true);
        webhookMention=c.getString("webhooks.mention","");
        webhookMentionOn=lowerSet(c.getStringList("webhooks.mention-on"));
        embedFields=new HashMap<>();
        for(final String type:List.of("join","change","blacklist","unknown")){
            final List<String> f=lowerList(c.getStringList("webhooks.embed.fields."+type));
            if(!f.isEmpty())embedFields.put(type,f);
        }
        signProbeEnabled=c.getBoolean("detection.sign-probe.enabled",false);
        signProbeRecheckMinutes=Math.max(0,c.getInt("detection.sign-probe.recheck-minutes",0));
        signProbeDoubleCheck=c.getBoolean("detection.sign-probe.double-check",true);
        probeOnAnticheatFlag=c.getBoolean("detection.sign-probe.on-anticheat-flag.enabled",true);
        anticheatEvents=List.copyOf(c.getStringList("detection.sign-probe.on-anticheat-flag.events"));
        anticheatCooldownMinutes=Math.max(1,c.getInt("detection.sign-probe.on-anticheat-flag.cooldown-minutes",10));
        alertUnknownNamespaces=c.getBoolean("detection.alert-unknown-namespaces",true);
        knownMods=new HashMap<>();
        for(final String line:c.getStringList("detection.known-mods")){
            final int eq=line.indexOf('=');
            if(eq>0)knownMods.put(line.substring(0,eq).trim().toLowerCase(),line.substring(eq+1).trim());
        }
        signProbeDelaySeconds=Math.max(1,c.getInt("detection.sign-probe.delay-seconds",5));
        signProbeKeys=new LinkedHashMap<>();
        //Format "clé.de.traduction=Nom du mod" (liste, car les clés contiennent des points)
        for(final String line:c.getStringList("detection.sign-probe.keys")){
            final int eq=line.indexOf('=');
            final String key=(eq>0?line.substring(0,eq):line).trim();
            if(!key.isEmpty())signProbeKeys.put(key,eq>0?line.substring(eq+1).trim():key);
        }
        webhookAlertBlacklist=c.getBoolean("webhooks.alert-blacklist",true);
        embedAvatarUrl=c.getString("webhooks.embed.avatar-url","https://mc-heads.net/avatar/%player%/64");

        riskEnabled=c.getBoolean("risk.enabled",true);
        riskThreshold=Math.max(1,c.getInt("risk.threshold",10));
        VerdictStore.Level level;
        try{
            level=VerdictStore.Level.valueOf(str(c,"risk.verdict","suspect").trim().toUpperCase(Locale.ROOT));
        }catch(IllegalArgumentException e){
            level=VerdictStore.Level.SUSPECT;
        }
        riskVerdict=level;
        riskPunish=c.getBoolean("risk.punish",false);

        signaturesEnabled=c.getBoolean("signatures.enabled",true);
        signaturesUrl=str(c,"signatures.url",Signatures.DEFAULT_URL).trim();
        signaturesRefreshHours=Math.max(1,c.getInt("signatures.refresh-hours",12));

        probeOnSuspiciousChannels=c.getBoolean("detection.sign-probe.on-suspicious-channels",true);

        webhookEnabled=c.getBoolean("webhooks.enabled",false);
        webhookUrl=str(c,"webhooks.url","").trim();
        summaryEnabled=c.getBoolean("webhooks.summary.enabled",false);
        summaryWeekly="weekly".equalsIgnoreCase(str(c,"webhooks.summary.interval","daily").trim());
        summaryHour=Math.max(0,Math.min(23,c.getInt("webhooks.summary.hour",9)));

        dashboardEnabled=c.getBoolean("dashboard.enabled",false);
        dashboardBind=str(c,"dashboard.bind","127.0.0.1").trim();
        dashboardPort=Math.max(1,Math.min(65535,c.getInt("dashboard.port",8765)));
        dashboardToken=str(c,"dashboard.token","").trim();
        dashboardTls=c.getBoolean("dashboard.tls.enabled",false);
        dashboardKeystore=str(c,"dashboard.tls.keystore","").trim();
        dashboardKeystorePassword=str(c,"dashboard.tls.password","");

        brandAliases=new LinkedHashMap<>();
        for(final String key:c.getKeys("brand-aliases")){
            final String name=c.getString("brand-aliases."+key,key);
            brandAliases.put(key.toLowerCase(),name==null?key:name);
        }
    }

    /** Actions à appliquer pour la n-ième infraction (sanctions graduées). */
    public @NotNull List<String> actionsForStrike(int strike){
        final Map.Entry<Integer,List<String>> e=graduatedSteps.floorEntry(strike);
        if(e!=null)return e.getValue();
        return graduatedSteps.isEmpty()?actions:graduatedSteps.firstEntry().getValue();
    }

    private static @NotNull String str(@NotNull ConfigSource c,@NotNull String path,@NotNull String def){
        final String v=c.getString(path,def);
        return v==null?def:v;
    }

    private static List<String> lowerList(List<String> in){
        final List<String> out=new ArrayList<>();
        for(final String s:in)if(s!=null&&!s.trim().isEmpty())out.add(s.trim().toLowerCase());
        return List.copyOf(out);
    }

    private static Set<String> lowerSet(List<String> in){
        return Set.copyOf(lowerList(in));
    }
}
