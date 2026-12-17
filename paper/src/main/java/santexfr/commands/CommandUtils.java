package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fonctions partagées par les sous-commandes. */
public final class CommandUtils{
    private CommandUtils(){}

    private static final int BAR_LENGTH=10;

    /** Envoie les lignes de stats triées avec barre de progression. */
    public static void sendStats(@NotNull CommandSender s,@NotNull String header,@NotNull Map<String,Integer> stats,int total){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        s.sendMessage(header);
        if(total==0||stats.isEmpty()){
            s.sendMessage(instance.getMessage("stats-empty"));
            return;
        }
        final List<Map.Entry<String,Integer>> sorted=new ArrayList<>(stats.entrySet());
        sorted.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
        for(final Map.Entry<String,Integer> entry:sorted){
            final double percent=Math.min(100.0,(entry.getValue()*100.0)/total);
            final int filled=(int)Math.round(percent/100.0*BAR_LENGTH);
            final String bar="§a"+"█".repeat(filled)+"§8"+"█".repeat(BAR_LENGTH-filled);
            s.sendMessage(instance.getRawMessage("stats-line")
                    .replace("%brand%",entry.getKey())
                    .replace("%count%",String.valueOf(entry.getValue()))
                    .replace("%bar%",bar)
                    .replace("%percent%",String.format("%.1f",percent)));
        }
    }

    public static @NotNull String csv(@NotNull String value){
        if(value.contains(",")||value.contains("\"")||value.contains("\n"))return "\""+value.replace("\"","\"\"")+"\"";
        return value;
    }

    /** "30m", "24h", "7d", "2w" -> millisecondes, ou -1 si invalide. */
    public static long parseDuration(@NotNull String input){
        final Matcher m=Pattern.compile("(\\d+)([mhdw])").matcher(input.toLowerCase());
        if(!m.matches())return -1;
        final long n=Long.parseLong(m.group(1));
        return switch(m.group(2)){
            case "m"->n*60_000L;
            case "h"->n*3_600_000L;
            case "d"->n*86_400_000L;
            default->n*604_800_000L;
        };
    }
}
