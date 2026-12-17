package santexfr.utils;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.Settings;

import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Construit la commande de ban selon le plugin de sanctions installé (LiteBans, LibertyBans, AdvancedBan) ou la config.
 * Syntaxe de l'action : "BAN:raison" ou "BAN:7d:raison" (la durée de l'action remplace blacklist.ban.duration).
 */
public final class BanHandler{
    private BanHandler(){}

    /** Plugin effectivement utilisé (résout "auto"). */
    public static @NotNull String resolvePlugin(@NotNull Settings st){
        if(!st.banPlugin.equals("auto"))return st.banPlugin;
        if(Bukkit.getPluginManager().getPlugin("LiteBans")!=null)return "litebans";
        if(Bukkit.getPluginManager().getPlugin("LibertyBans")!=null)return "libertybans";
        if(Bukkit.getPluginManager().getPlugin("AdvancedBan")!=null)return "advancedban";
        return "vanilla";
    }

    /**
     * Bannit le joueur. Avec un plugin de sanctions : commande console. En vanilla : API Paper,
     * qui gère aussi les bans temporaires (le /ban vanilla ne sait pas le faire).
     */
    public static void ban(@NotNull Player p,@NotNull String actionValue){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        final Settings st=inst.getSettings();
        if(resolvePlugin(st).equals("vanilla")){
            final String[] dr=splitDuration(st,actionValue);
            final long ms=dr[0].isEmpty()?0:parseMillis(dr[0]);
            final Instant expires=ms>0?Instant.now().plusMillis(ms):null;
            inst.debug("Ban vanilla de "+p.getName()+" ("+(expires==null?"permanent":dr[0])+") : "+dr[1]);
            ClientDetectorExtra.getServerImplementation().entity(p).run(()->p.ban(dr[1].isEmpty()?null:dr[1],expires,"ClientDetectorExtra",true));
            return;
        }
        final String cmd=buildCommand(p.getName(),actionValue);
        inst.debug("Ban de "+p.getName()+" : /"+cmd);
        ClientDetectorExtra.getServerImplementation().global().run(()->Bukkit.dispatchCommand(Bukkit.getConsoleSender(),cmd));
    }

    /** [durée ("" = permanent), raison] */
    private static @NotNull String[] splitDuration(@NotNull Settings st,@NotNull String actionValue){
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
    static long parseMillis(@NotNull String d){
        final Matcher m=Pattern.compile("(?i)(\\d+)([smhdwy])").matcher(d);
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

    /** Commande console à exécuter pour bannir. */
    public static @NotNull String buildCommand(@NotNull String player,@NotNull String actionValue){
        final Settings st=ClientDetectorExtra.getInstance().getSettings();
        final String[] dr=splitDuration(st,actionValue);
        final String duration=dr[0];
        final String reason=dr[1];

        final String plugin=resolvePlugin(st);
        final boolean temp=!duration.isEmpty();
        final String template=switch(plugin){
            case "litebans"->temp?"litebans:tempban %player% %duration% %reason%":"litebans:ban %player% %reason%";
            case "libertybans"->temp?"libertybans:ban %player% %duration% %reason%":"libertybans:ban %player% %reason%";
            case "advancedban"->temp?"advancedban:tempban %player% %duration% %reason%":"advancedban:ban %player% %reason%";
            case "custom"->temp?st.customTempBanCommand:st.customBanCommand;
            default->"minecraft:ban %player% %reason%";
        };
        return template.replace("%player%",player).replace("%duration%",duration).replace("%reason%",reason).trim();
    }
}
