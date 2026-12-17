package santexfr;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.common.UpdateChecker;

import java.util.Map;

@SuppressWarnings({"unused", "UnusedReturnValue"})
public class Updater{
    private static boolean started=false;

    //METHODS (STATICS)
    /** Vérifie maintenant puis toutes les 6 heures. */
    public static void checkForUpdates(){
        if(started)return;
        started=true;
        ClientDetectorExtra.getServerImplementation().async().runAtFixedRate(Updater::check,0L,20L*60*60*6);
    }

    private static void check(){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        try{
            final String currentVersion=inst.getPluginMeta().getVersion();
            final String latestTag=UpdateChecker.check(currentVersion);
            if(latestTag==null)return;
            for(final String line:inst.getMessageList("update-console"))
                inst.getLogger().warning(ChatColor.stripColor(fill(line,currentVersion,latestTag)));
            ClientDetectorExtra.getServerImplementation().global().run(()->{
                for(final Player p:Bukkit.getOnlinePlayers())notify(p);
            });
        }catch(Exception e){
            inst.getLogger().warning("Update check failed: "+e.getMessage());
        }
    }

    /** Prévient un admin si une mise à jour est disponible. */
    public static void notify(@NotNull Player p){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        final String latest=UpdateChecker.latestAvailable();
        if(latest==null||!p.hasPermission(inst.getAdminPermission()))return;
        p.sendMessage(inst.getComponent("update-ingame",Map.of(
                "%current%",inst.getPluginMeta().getVersion(),
                "%latest%",latest,
                "%url%",UpdateChecker.releaseUrl())));
    }

    private static @NotNull String fill(@NotNull String line,@NotNull String current,@NotNull String latest){
        return line.replace("%current%",current).replace("%latest%",latest).replace("%url%",UpdateChecker.releaseUrl());
    }
}
