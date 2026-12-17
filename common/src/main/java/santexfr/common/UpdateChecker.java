package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Vérifie la dernière release GitHub (commun à toutes les plateformes). */
public final class UpdateChecker{
    public static final String USER="SanTexFR";
    public static final String REPO="ClientDetectorExtra";
    private static final Pattern TAG=Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");

    private static volatile String latestAvailable;

    private UpdateChecker(){}

    public static @NotNull String releaseUrl(){
        return "https://github.com/"+USER+"/"+REPO+"/releases/latest";
    }

    /** Version plus récente déjà trouvée, ou null. */
    public static @Nullable String latestAvailable(){
        return latestAvailable;
    }

    /**
     * Interroge GitHub (bloquant : à appeler en async).
     * @return la nouvelle version si elle vient d'être découverte, null sinon (déjà signalée, à jour ou erreur)
     */
    public static @Nullable String check(@NotNull String currentVersion)throws Exception{
        final String latest=latestTag();
        if(!isNewerVersion(latest,currentVersion)||latest.equals(latestAvailable))return null;
        latestAvailable=latest;
        return latest;
    }

    public static @NotNull String latestTag()throws Exception{
        final HttpURLConnection connection=(HttpURLConnection)URI.create("https://api.github.com/repos/"+USER+"/"+REPO+"/releases/latest").toURL().openConnection();
        connection.setRequestProperty("Accept","application/vnd.github+json");
        connection.setRequestProperty("User-Agent",REPO+"-UpdateChecker");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        final StringBuilder json=new StringBuilder();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8))){
            String line;
            while((line=reader.readLine())!=null)json.append(line);
        }
        final Matcher m=TAG.matcher(json);
        if(!m.find())throw new IllegalStateException("tag_name not found");
        return m.group(1);
    }

    /** "v1.5.1" est-elle plus récente que "1.5.0" ? Un suffixe (-SNAPSHOT...) est ignoré. */
    public static boolean isNewerVersion(@NotNull String latest,@NotNull String current){
        try{
            final String[] l=clean(latest).split("\\.");
            final String[] c=clean(current).split("\\.");
            for(int i=0;i<Math.max(l.length,c.length);i++){
                final int vl=i<l.length?Integer.parseInt(l[i]):0;
                final int vc=i<c.length?Integer.parseInt(c[i]):0;
                if(vl!=vc)return vl>vc;
            }
        }catch(NumberFormatException e){
            return false;
        }
        return false;
    }

    private static String clean(String v){
        String s=v.trim();
        if(s.startsWith("v")||s.startsWith("V"))s=s.substring(1);
        final int dash=s.indexOf('-');
        return dash>0?s.substring(0,dash):s;
    }
}
