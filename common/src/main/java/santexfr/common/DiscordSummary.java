package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Résumé Discord quotidien ou hebdomadaire : joueurs et clients (historique), détections par règle, nouveaux mods.
 * Les compteurs sont gardés dans summary-data.properties pour survivre à un redémarrage.
 */
public final class DiscordSummary{
    private static final long CHECK_MS=10*60_000L;
    private static final int MAX_FIELD=1000;

    private static final Map<String,Integer> detections=new ConcurrentHashMap<>();
    private static final Set<String> newMods=ConcurrentHashMap.newKeySet();
    private static volatile long periodStart;
    private static volatile long lastSent;
    private static volatile boolean dirty;
    private static volatile boolean loaded;

    private DiscordSummary(){}

    static void start(@NotNull Settings st){
        if(!st.summaryEnabled)return;
        Tasks.every("discord-summary",DiscordSummary::tick,30_000L,CHECK_MS);
    }

    static void stop(){
        save();
    }

    /** Une règle s'est déclenchée. */
    static void onDetection(@NotNull String rule){
        if(!Platform.get().settings().summaryEnabled)return;
        load();
        detections.merge(rule,1,Integer::sum);
        dirty=true;
    }

    /** Canaux jamais vus sur le serveur. */
    static void onNewMods(@NotNull Collection<String> namespaces){
        if(!Platform.get().settings().summaryEnabled)return;
        load();
        newMods.addAll(namespaces);
        dirty=true;
    }

    private static void tick(){
        load();
        final Settings st=Platform.get().settings();
        final long now=System.currentTimeMillis();
        if(lastSent==0){
            //Premier lancement : on commence à compter, le premier résumé partira à la prochaine échéance
            lastSent=now;
            if(periodStart==0)periodStart=now;
            dirty=true;
        }else if(now>=nextDue(lastSent,st)){
            send(st,now);
        }
        save();
    }

    /** Prochaine échéance après le dernier envoi : la prochaine heure configurée, puis 6 jours de plus en hebdomadaire. */
    static long nextDue(long last,@NotNull Settings st){
        final ZoneId zone=ZoneId.systemDefault();
        LocalDateTime due=LocalDateTime.ofInstant(Instant.ofEpochMilli(last),zone)
                .withHour(st.summaryHour).withMinute(0).withSecond(0).withNano(0);
        if(!due.atZone(zone).toInstant().isAfter(Instant.ofEpochMilli(last)))due=due.plusDays(1);
        if(st.summaryWeekly)due=due.plusDays(6);
        return due.atZone(zone).toInstant().toEpochMilli();
    }

    /** Construit et envoie le résumé, puis remet les compteurs à zéro. */
    static void send(@NotNull Settings st,long now){
        final Platform platform=Platform.get();
        if(!st.webhookUrl.isEmpty()){
            final Map<String,String> fields=fields(st,platform,periodStart==0?lastSent:periodStart);
            final String title=platform.plainMessage(st.summaryWeekly?"webhook-summary-weekly-title":"webhook-summary-daily-title");
            DiscordWebhook.sendEmbed(st.webhookUrl,"",title,0x5865F2,null,fields,false);
        }
        detections.clear();
        newMods.clear();
        periodStart=now;
        lastSent=now;
        dirty=true;
    }

    /** Champs de l'embed (texte brut, valeurs nettoyées pour Discord). */
    static @NotNull Map<String,String> fields(@NotNull Settings st,@NotNull Platform platform,long since){
        final Map<String,String> fields=new LinkedHashMap<>();
        final String none=platform.plainMessage("webhook-summary-none");
        final HistoryManager history=platform.history();
        if(history!=null){
            fields.put(platform.plainMessage("webhook-summary-players"),String.valueOf(history.getUniquePlayersSince(since)));
            final Map<String,Integer> clients=new HashMap<>();
            history.getStatsSince(since).forEach((brand,count)->clients.merge(platform.baseBrand(brand),count,Integer::sum));
            fields.put(platform.plainMessage("webhook-summary-clients"),top(clients,8,none));
        }else{
            fields.put(platform.plainMessage("webhook-summary-players"),platform.plainMessage("webhook-summary-no-history"));
        }
        final int total=detections.values().stream().mapToInt(Integer::intValue).sum();
        fields.put(platform.plainMessage("webhook-summary-detections"),total==0?none:total+"\n"+top(detections,8,none));
        final List<String> mods=new ArrayList<>(newMods);
        Collections.sort(mods);
        fields.put(platform.plainMessage("webhook-summary-new-mods"),mods.isEmpty()?none:clip(String.join(", ",mods)));
        return fields;
    }

    private static @NotNull String top(@NotNull Map<String,Integer> counts,int limit,@NotNull String none){
        if(counts.isEmpty())return none;
        final List<Map.Entry<String,Integer>> list=new ArrayList<>(counts.entrySet());
        list.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
        final StringBuilder sb=new StringBuilder();
        for(int i=0;i<Math.min(limit,list.size());i++){
            if(i>0)sb.append('\n');
            sb.append(Sanitize.forDiscord(list.get(i).getKey())).append(" : ").append(list.get(i).getValue());
        }
        return clip(sb.toString());
    }

    private static @NotNull String clip(@NotNull String s){
        final String safe=Sanitize.forDiscord(s);
        return safe.length()>MAX_FIELD?safe.substring(0,MAX_FIELD-3)+"...":safe;
    }

    //SAUVEGARDE

    private static File file(){
        return new File(Platform.get().dataFolder(),"summary-data.properties");
    }

    private static synchronized void load(){
        if(loaded)return;
        loaded=true;
        final File f=file();
        if(!f.isFile())return;
        final Properties p=new Properties();
        try(Reader r=Files.newBufferedReader(f.toPath(),StandardCharsets.UTF_8)){
            p.load(r);
        }catch(IOException e){
            Platform.get().debug("summary-data.properties illisible : "+e.getMessage());
            return;
        }
        periodStart=parseLong(p.getProperty("period-start"));
        lastSent=parseLong(p.getProperty("last-sent"));
        for(final String key:p.stringPropertyNames()){
            if(key.startsWith("detections."))detections.merge(key.substring(11),(int)parseLong(p.getProperty(key)),Integer::sum);
        }
        final String mods=p.getProperty("new-mods","");
        for(final String m:mods.split(","))if(!m.isBlank())newMods.add(m.trim());
    }

    private static synchronized void save(){
        if(!dirty||!loaded)return;
        dirty=false;
        final Properties p=new Properties();
        p.setProperty("period-start",String.valueOf(periodStart));
        p.setProperty("last-sent",String.valueOf(lastSent));
        detections.forEach((rule,n)->p.setProperty("detections."+rule,String.valueOf(n)));
        p.setProperty("new-mods",String.join(",",newMods));
        try(Writer w=Files.newBufferedWriter(file().toPath(),StandardCharsets.UTF_8)){
            p.store(w,"ClientDetectorExtra - Discord summary counters");
        }catch(IOException e){
            Platform.get().logger().warning("Écriture de summary-data.properties impossible : "+e.getMessage());
        }
    }

    private static long parseLong(String s){
        try{
            return s==null?0:Long.parseLong(s.trim());
        }catch(NumberFormatException e){
            return 0;
        }
    }
}
