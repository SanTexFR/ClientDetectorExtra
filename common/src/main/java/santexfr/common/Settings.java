package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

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
    public final boolean whitelistMode;
    public final boolean observeOnly;
    public final int kickDelaySeconds;
    public final List<String> allowedBrands;
    public final List<String> restrictedBrands;
    public final List<String> restrictedMods;
    public final List<String> actions;

    //GRADUATED
    public final boolean graduatedEnabled;
    public final int graduatedWindowDays;
    /** Numéro d'infraction -> actions, trié. La dernière étape s'applique aux infractions suivantes. */
    public final TreeMap<Integer,List<String>> graduatedSteps;

    public final boolean alertUnknownClient;

    //DETECTION AVANCÉE
    public final boolean spoofCheck;
    public final boolean punishSpoof;
    /** regex du brand -> nom du client qui l'imite */
    public final LinkedHashMap<Pattern,String> spoofBrands;
    public final boolean requireChannels;
    /** mot-clé du brand -> espaces de noms dont au moins un doit être enregistré */
    public final LinkedHashMap<String,List<String>> requiredChannels;
    public final boolean signProbeEnabled;
    public final int signProbeRecheckMinutes;
    public final boolean signProbeDoubleCheck;
    public final boolean probeOnAnticheatFlag;
    public final List<String> anticheatEvents;
    public final int anticheatCooldownMinutes;
    public final boolean geyserCheck;
    public final boolean blankBrandCheck;
    public final List<String> hiderMods;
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
        whitelistMode=c.getString("blacklist.mode","blacklist").equalsIgnoreCase("whitelist");
        observeOnly=c.getBoolean("blacklist.observe-only",false);
        kickDelaySeconds=Math.max(0,c.getInt("blacklist.kick-delay-seconds",0));
        allowedBrands=lowerList(c.getStringList("blacklist.allowed-brands"));
        restrictedBrands=lowerList(c.getStringList("blacklist.restricted-brands"));
        restrictedMods=lowerList(c.getStringList("blacklist.restricted-mods"));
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
        spoofCheck=c.getBoolean("detection.spoof-check",true);
        punishSpoof=c.getBoolean("detection.punish-spoof",false);
        spoofBrands=new LinkedHashMap<>();
        for(final String line:c.getStringList("detection.spoof-brands")){
            final int eq=line.lastIndexOf('=');
            final String regex=(eq>0?line.substring(0,eq):line).trim();
            try{
                spoofBrands.put(Pattern.compile(regex,Pattern.CASE_INSENSITIVE),eq>0?line.substring(eq+1).trim():regex);
            }catch(PatternSyntaxException ignored){}
        }
        requireChannels=c.getBoolean("detection.require-channels.enabled",false);
        requiredChannels=new LinkedHashMap<>();
        for(final String line:c.getStringList("detection.require-channels.rules")){
            final int eq=line.indexOf('=');
            if(eq<=0)continue;
            requiredChannels.put(line.substring(0,eq).trim().toLowerCase(),lowerList(Arrays.asList(line.substring(eq+1).split(","))));
        }
        signProbeEnabled=c.getBoolean("detection.sign-probe.enabled",false);
        signProbeRecheckMinutes=Math.max(0,c.getInt("detection.sign-probe.recheck-minutes",0));
        signProbeDoubleCheck=c.getBoolean("detection.sign-probe.double-check",true);
        probeOnAnticheatFlag=c.getBoolean("detection.sign-probe.on-anticheat-flag.enabled",true);
        anticheatEvents=List.copyOf(c.getStringList("detection.sign-probe.on-anticheat-flag.events"));
        anticheatCooldownMinutes=Math.max(1,c.getInt("detection.sign-probe.on-anticheat-flag.cooldown-minutes",10));
        geyserCheck=c.getBoolean("detection.fake-geyser-check",true);
        blankBrandCheck=c.getBoolean("detection.blank-brand-check",true);
        hiderMods=lowerList(c.getStringList("detection.hider-mods"));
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

    private static List<String> lowerList(List<String> in){
        final List<String> out=new ArrayList<>();
        for(final String s:in)if(s!=null&&!s.trim().isEmpty())out.add(s.trim().toLowerCase());
        return List.copyOf(out);
    }

    private static Set<String> lowerSet(List<String> in){
        return Set.copyOf(lowerList(in));
    }
}
