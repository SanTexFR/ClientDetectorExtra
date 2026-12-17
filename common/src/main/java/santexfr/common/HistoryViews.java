package santexfr.common;

import org.jetbrains.annotations.NotNull;
import santexfr.api.HistoryEntry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Function;

/**
 * Réponses des commandes history, lookup, strikes, stats et export, communes à Velocity et Fabric.
 * Chaque ligne est un modèle MiniMessage + des placeholders que la plateforme affiche (en les échappant).
 * Les méthodes qui lisent la base sont bloquantes : à appeler en async.
 */
public final class HistoryViews{
    private static final int BAR_LENGTH=10;

    /** Accès aux messages de langue (texte MiniMessage brut). */
    public interface Messages{
        @NotNull String raw(@NotNull String key);

        @NotNull List<String> rawList(@NotNull String key);
    }

    /** Ligne à afficher : modèle MiniMessage + paires placeholder/valeur. */
    public record Line(@NotNull String raw,@NotNull String... placeholders){}

    private HistoryViews(){}

    private static SimpleDateFormat dateFormat(){
        return new SimpleDateFormat("dd/MM/yyyy HH:mm");
    }

    public static @NotNull List<Line> history(@NotNull HistoryManager h,@NotNull Messages m,@NotNull String name,int limit){
        final List<Line> lines=new ArrayList<>();
        final List<HistoryEntry> entries=h.getHistory(name,limit);
        if(entries.isEmpty()){
            lines.add(new Line(m.raw("prefix")+m.raw("history-empty")));
            return lines;
        }
        lines.add(new Line(m.raw("prefix")+m.raw("history-header"),"%player%",name));
        final SimpleDateFormat fmt=dateFormat();
        for(final HistoryEntry e:entries){
            lines.add(new Line(m.raw("history-line"),"%date%",fmt.format(new Date(e.time())),"%brand%",e.brand(),
                    "%is_bedrock%",m.raw(e.bedrock()?"bool-yes":"bool-no")));
        }
        return lines;
    }

    public static @NotNull List<Line> lookup(@NotNull HistoryManager h,@NotNull Messages m,@NotNull String name,boolean online){
        final HistoryManager.Lookup l=h.lookup(name);
        if(l==null)return List.of(new Line(m.raw("prefix")+m.raw("history-empty")));
        final SimpleDateFormat fmt=dateFormat();
        final List<Map.Entry<String,Integer>> brands=new ArrayList<>(l.brands().entrySet());
        brands.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
        final List<String> parts=new ArrayList<>();
        for(final Map.Entry<String,Integer> b:brands)parts.add(b.getKey()+" ("+b.getValue()+")");
        final List<Line> lines=new ArrayList<>();
        for(final String line:m.rawList("lookup")){
            lines.add(new Line(line.replace("%status%",m.raw(online?"lookup-online":"lookup-offline")),
                    "%player%",name,"%last_brand%",l.lastBrand(),"%is_bedrock%",m.raw(l.lastBedrock()?"bool-yes":"bool-no"),
                    "%joins%",String.valueOf(l.joins()),"%first_seen%",fmt.format(new Date(l.firstSeen())),
                    "%last_seen%",fmt.format(new Date(l.lastSeen())),"%brands%",String.join(", ",parts),
                    "%violations%",String.valueOf(l.violations())));
        }
        return lines;
    }

    public static @NotNull List<Line> strikes(@NotNull HistoryManager h,@NotNull Messages m,@NotNull String name,boolean reset,int limit){
        final String uuid=h.findUuid(name);
        if(uuid==null)return List.of(new Line(m.raw("prefix")+m.raw("history-empty")));
        if(reset){
            final int removed=h.resetStrikes(uuid);
            return List.of(new Line(m.raw("prefix")+m.raw("strikes-reset"),"%player%",name,"%count%",String.valueOf(removed)));
        }
        final int total=h.countStrikes(uuid);
        if(total==0)return List.of(new Line(m.raw("prefix")+m.raw("strikes-none"),"%player%",name));
        final List<Line> lines=new ArrayList<>();
        lines.add(new Line(m.raw("prefix")+m.raw("strikes-header"),"%player%",name,"%count%",String.valueOf(total)));
        final SimpleDateFormat fmt=dateFormat();
        for(final HistoryManager.Strike s:h.getStrikes(uuid,limit)){
            lines.add(new Line(m.raw("strikes-line"),"%date%",fmt.format(new Date(s.time())),"%reason%",s.reason()));
        }
        return lines;
    }

    /** Lignes de stats triées avec barre de progression (la barre est insérée dans le modèle, pas échappée). */
    public static @NotNull List<Line> stats(@NotNull Messages m,@NotNull String header,@NotNull Map<String,Integer> stats,int total){
        final List<Line> lines=new ArrayList<>();
        lines.add(new Line(header));
        if(total==0||stats.isEmpty()){
            lines.add(new Line(m.raw("prefix")+m.raw("stats-empty")));
            return lines;
        }
        final List<Map.Entry<String,Integer>> sorted=new ArrayList<>(stats.entrySet());
        sorted.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
        for(final Map.Entry<String,Integer> e:sorted){
            final double percent=Math.min(100.0,(e.getValue()*100.0)/total);
            final int filled=(int)Math.round(percent/100.0*BAR_LENGTH);
            final String bar="<green>"+"█".repeat(filled)+"</green><dark_gray>"+"█".repeat(BAR_LENGTH-filled)+"</dark_gray>";
            lines.add(new Line(m.raw("stats-line").replace("%bar%",bar),"%brand%",e.getKey(),
                    "%count%",String.valueOf(e.getValue()),"%percent%",String.format(Locale.ROOT,"%.1f",percent)));
        }
        return lines;
    }

    /** Stats sur une période, à partir de l'historique (joueurs uniques par client). */
    public static @NotNull List<Line> statsPeriod(@NotNull HistoryManager h,@NotNull Messages m,@NotNull Function<String,String> baseBrand,
                                                @NotNull String period,long durationMs){
        final long since=System.currentTimeMillis()-durationMs;
        final Map<String,Integer> merged=new HashMap<>();
        h.getStatsSince(since).forEach((brand,count)->merged.merge(baseBrand.apply(brand),count,Integer::sum));
        return stats(m,m.raw("prefix")+m.raw("stats-header-period").replace("%period%",period),merged,h.getUniquePlayersSince(since));
    }

    /** "30s", "30m", "24h", "7d", "2w", "1y" -> millisecondes, ou -1 si invalide. */
    public static long parseDuration(@NotNull String input){
        final String s=input.toLowerCase(Locale.ROOT);
        if(s.length()<2)return -1;
        final long n;
        try{
            n=Long.parseLong(s.substring(0,s.length()-1));
        }catch(NumberFormatException e){
            return -1;
        }
        if(n<=0)return -1;
        return switch(s.charAt(s.length()-1)){
            case 's'->n*1_000L;
            case 'm'->n*60_000L;
            case 'h'->n*3_600_000L;
            case 'd'->n*86_400_000L;
            case 'w'->n*604_800_000L;
            case 'y'->n*31_536_000_000L;
            default->-1;
        };
    }

    /**
     * Export CSV dans dataFolder/exports.
     * @param online stats actuelles (client -> joueurs), utilisées pour "stats" sans durée
     */
    public static @NotNull Line export(@NotNull HistoryManager h,@NotNull Messages m,@NotNull File dataFolder,@NotNull String what,
                                       long durationMs,@NotNull Map<String,Integer> online,@NotNull Function<String,String> baseBrand){
        final File dir=new File(dataFolder,"exports");
        dir.mkdirs();
        final File file=new File(dir,what+"-"+new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date())+".csv");
        try(Writer w=new OutputStreamWriter(new FileOutputStream(file),StandardCharsets.UTF_8)){
            final int rows;
            if(what.equals("history")){
                rows=h.exportCsv(durationMs>0?System.currentTimeMillis()-durationMs:0L,w);
            }else{
                final Map<String,Integer> stats=new HashMap<>();
                if(durationMs>0)h.getStatsSince(System.currentTimeMillis()-durationMs).forEach((b,c)->stats.merge(baseBrand.apply(b),c,Integer::sum));
                else stats.putAll(online);
                w.write("client,players\n");
                final List<Map.Entry<String,Integer>> sorted=new ArrayList<>(stats.entrySet());
                sorted.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
                for(final Map.Entry<String,Integer> e:sorted)w.write(csv(e.getKey())+","+e.getValue()+"\n");
                rows=sorted.size();
            }
            return new Line(m.raw("prefix")+m.raw("export-done"),"%rows%",String.valueOf(rows),"%file%","exports/"+file.getName());
        }catch(Exception e){
            return new Line(m.raw("prefix")+m.raw("export-error"),"%error%",String.valueOf(e.getMessage()));
        }
    }

    private static @NotNull String csv(@NotNull String value){
        if(value.contains(",")||value.contains("\"")||value.contains("\n"))return "\""+value.replace("\"","\"\"")+"\"";
        return value;
    }
}
