package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Construit la commande de ban selon le plugin de sanctions (LiteBans, LibertyBans, AdvancedBan, custom).
 * Syntaxe de l'action : "BAN:raison" ou "BAN:7d:raison" (la durée de l'action remplace blacklist.ban.duration).
 */
public final class BanCommands{
    private static final Pattern DURATION=Pattern.compile("(?i)(\\d+)([smhdwy])");

    private BanCommands(){}

    /** [durée ("" = permanent), raison] */
    public static @NotNull String[] splitDuration(@NotNull Settings st,@NotNull String actionValue){
        String duration=st.banDuration==null?"":st.banDuration.trim();
        String reason=actionValue;
        final int idx=actionValue.indexOf(':');
        if(idx>0&&actionValue.substring(0,idx).trim().matches("(?i)\\d+[smhdwy]|perm|permanent")){
            duration=actionValue.substring(0,idx).trim();
            reason=actionValue.substring(idx+1).trim();
        }
        if(duration.equalsIgnoreCase("perm")||duration.equalsIgnoreCase("permanent"))duration="";
        return new String[]{duration,reason};
    }

    /** "30s", "10m", "12h", "7d", "2w", "1y" -> millisecondes (0 si invalide). */
    public static long parseMillis(@NotNull String d){
        final Matcher m=DURATION.matcher(d);
        if(!m.matches())return 0;
        final long n=Long.parseLong(m.group(1));
        return switch(m.group(2).toLowerCase()){
            case "s"->n*1000L;
            case "m"->n*60_000L;
            case "h"->n*3_600_000L;
            case "d"->n*86_400_000L;
            case "w"->n*604_800_000L;
            default->n*31_536_000_000L;
        };
    }

    /**
     * Commande console à exécuter pour bannir.
     * @param plugin     plugin de sanctions résolu (litebans, libertybans, advancedban, custom, vanilla)
     * @param namespaced préfixe "plugin:" (Paper) pour éviter les conflits avec d'autres commandes ; false sur un proxy
     */
    public static @NotNull String build(@NotNull Settings st,@NotNull String plugin,boolean namespaced,@NotNull String player,@NotNull String actionValue){
        final String[] dr=splitDuration(st,actionValue);
        final String duration=dr[0];
        final String reason=dr[1];
        final boolean temp=!duration.isEmpty();
        final String template=switch(plugin){
            case "litebans"->(namespaced?"litebans:":"")+(temp?"tempban %player% %duration% %reason%":"ban %player% %reason%");
            case "libertybans"->(namespaced?"libertybans:":"")+(temp?"ban %player% %duration% %reason%":"ban %player% %reason%");
            case "advancedban"->(namespaced?"advancedban:":"")+(temp?"tempban %player% %duration% %reason%":"ban %player% %reason%");
            case "custom"->temp?st.customTempBanCommand:st.customBanCommand;
            default->(namespaced?"minecraft:":"")+"ban %player% %reason%";
        };
        return template.replace("%player%",player).replace("%duration%",duration).replace("%reason%",reason).trim();
    }
}
