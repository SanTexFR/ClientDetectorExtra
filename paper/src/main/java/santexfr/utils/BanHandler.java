package santexfr.utils;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.BanCommands;
import santexfr.common.Settings;

import java.time.Instant;

/**
 * Applique les bans : plugin de sanctions (LiteBans, LibertyBans, AdvancedBan), proxy Velocity, commande custom ou vanilla.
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
        if(resolvePlugin(st).equals("proxy")&&p.isOnline()){
            inst.debug("Ban de "+p.getName()+" relayé au proxy : "+actionValue);
            ProxyBridge.requestBan(p,actionValue);
            return;
        }
        if(resolvePlugin(st).equals("vanilla")){
            final String[] dr=BanCommands.splitDuration(st,actionValue);
            final long ms=dr[0].isEmpty()?0:BanCommands.parseMillis(dr[0]);
            final Instant expires=ms>0?Instant.now().plusMillis(ms):null;
            inst.debug("Ban vanilla de "+p.getName()+" ("+(expires==null?"permanent":dr[0])+") : "+dr[1]);
            //Joueur déconnecté pendant le délai de grâce : on bannit son compte quand même
            if(p.isOnline())ClientDetectorExtra.getServerImplementation().entity(p).run(()->p.ban(dr[1].isEmpty()?null:dr[1],expires,"ClientDetectorExtra",true));
            else ClientDetectorExtra.getServerImplementation().global().run(()->Bukkit.getOfflinePlayer(p.getUniqueId()).ban(dr[1].isEmpty()?null:dr[1],expires,"ClientDetectorExtra"));
            return;
        }
        final String cmd=buildCommand(p.getName(),actionValue);
        inst.debug("Ban de "+p.getName()+" : /"+cmd);
        ClientDetectorExtra.getServerImplementation().global().run(()->Bukkit.dispatchCommand(Bukkit.getConsoleSender(),cmd));
    }

    /** Commande console à exécuter pour bannir. */
    public static @NotNull String buildCommand(@NotNull String player,@NotNull String actionValue){
        final Settings st=ClientDetectorExtra.getInstance().getSettings();
        return BanCommands.build(st,resolvePlugin(st),true,player,actionValue);
    }
}
