package santexfr;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@SuppressWarnings({"unused", "UnusedReturnValue"})
public class Updater{
    //VARIABLES (STATICS)
    public static final@NotNull String USER="SanTexFR";
    public static final@NotNull String REPO="ClientDetectorExtra";

    private static volatile String latestAvailable=null;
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
            final String latestTag=getLatestTag();
            final String currentVersion=inst.getPluginMeta().getVersion();
            if(!isNewerVersion(latestTag,currentVersion)||latestTag.equals(latestAvailable))return;
            latestAvailable=latestTag;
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
        if(latestAvailable==null||!p.hasPermission(inst.getAdminPermission()))return;
        p.sendMessage(inst.getComponent("update-ingame",Map.of(
                "%current%",inst.getPluginMeta().getVersion(),
                "%latest%",latestAvailable,
                "%url%",releaseUrl())));
    }

    private static @NotNull String releaseUrl(){
        return "https://github.com/"+USER+"/"+REPO+"/releases/latest";
    }

    private static @NotNull String fill(@NotNull String line,@NotNull String current,@NotNull String latest){
        return line.replace("%current%",current).replace("%latest%",latest).replace("%url%",releaseUrl());
    }

    public static@NotNull String getLatestTag()throws Exception{
        final URL url=URI.create("https://api.github.com/repos/"+USER+"/"+REPO+"/releases/latest").toURL();
        final HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        connection.setRequestProperty("Accept","application/vnd.github+json");
        connection.setRequestProperty("User-Agent",REPO+"-UpdateChecker");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);

        final BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8));
        final StringBuilder json=new StringBuilder();
        String line;
        while((line=reader.readLine())!=null){
            json.append(line);
        }reader.close();

        final Matcher m=Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if(!m.find())throw new IllegalStateException("tag_name not found");
        return m.group(1);
    }
    public static boolean isNewerVersion(@NotNull String latest, @NotNull String current) {
        try {
            String[] latestParts = latest.replace("v", "").split("\\.");
            String[] currentParts = current.replace("v", "").split("\\.");

            int length = Math.max(latestParts.length, currentParts.length);
            for (int i = 0; i < length; i++) {
                int vLatest = i < latestParts.length ? Integer.parseInt(latestParts[i]) : 0;
                int vCurrent = i < currentParts.length ? Integer.parseInt(currentParts[i]) : 0;

                if (vLatest > vCurrent) return true;
                if (vLatest < vCurrent) return false;
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }
}