package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

public class DiscordWebhook{
    /** Message texte simple. */
    public static void send(String urlString,String content){
        post(urlString,"{\"content\":\""+escape(content)+"\"}");
    }

    /**
     * Message en embed : titre, couleur, avatar du joueur et champs (nom -> valeur, affichés en ligne).
     * @param avatarPlayer pseudo du joueur pour la miniature, ou null
     */
    public static void sendEmbed(String urlString,@NotNull String title,int color,@Nullable String avatarPlayer,@NotNull Map<String,String> fields){
        sendEmbed(urlString,"",title,color,avatarPlayer,fields);
    }

    /** Embed précédé d'un texte (ex : mention d'un rôle "<@&id>" ou "@here"), vide pour aucun. */
    public static void sendEmbed(String urlString,@NotNull String content,@NotNull String title,int color,@Nullable String avatarPlayer,@NotNull Map<String,String> fields){
        sendEmbed(urlString,content,title,color,avatarPlayer,fields,true);
    }

    /** @param inline champs côte à côte (true) ou l'un sous l'autre (false, pour les listes) */
    public static void sendEmbed(String urlString,@NotNull String content,@NotNull String title,int color,@Nullable String avatarPlayer,
                                 @NotNull Map<String,String> fields,boolean inline){
        final StringBuilder json=new StringBuilder("{");
        if(!content.isEmpty())json.append("\"content\":\"").append(escape(content)).append("\",");
        json.append("\"embeds\":[{\"title\":\"").append(escape(title)).append("\",\"color\":").append(color);
        if(avatarPlayer!=null){
            final String avatarUrl=Platform.get().settings().embedAvatarUrl;
            if(!avatarUrl.isEmpty())json.append(",\"thumbnail\":{\"url\":\"").append(escape(avatarUrl.replace("%player%",avatarPlayer))).append("\"}");
        }
        json.append(",\"fields\":[");
        boolean first=true;
        for(final Map.Entry<String,String> f:fields.entrySet()){
            if(!first)json.append(',');
            first=false;
            json.append("{\"name\":\"").append(escape(f.getKey())).append("\",\"value\":\"").append(escape(f.getValue())).append("\",\"inline\":").append(inline).append('}');
        }
        json.append("],\"footer\":{\"text\":\"ClientDetectorExtra\"},\"timestamp\":\"").append(Instant.now()).append("\"}]}");
        post(urlString,json.toString());
    }

    /** Convertit une couleur "#RRGGBB" en entier, avec une valeur par défaut. */
    public static int color(@Nullable String hex,int def){
        try{
            return hex==null?def:Integer.parseInt(hex.replace("#",""),16);
        }catch(NumberFormatException e){
            return def;
        }
    }

    private static @NotNull String escape(@NotNull String s){
        final StringBuilder sb=new StringBuilder();
        for(final char c:s.toCharArray()){
            switch(c){
                case '"'->sb.append("\\\"");
                case '\\'->sb.append("\\\\");
                case '\n'->sb.append("\\n");
                case '\r'->{}
                case '\t'->sb.append("\\t");
                default->{
                    if(c<0x20)sb.append(String.format("\\u%04x",(int)c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    private static void post(String urlString,String json){
        if(urlString==null||urlString.isEmpty())return;
        Platform.get().debug("Webhook Discord : "+json);
        Platform.get().runAsync(()->{
            try{
                final HttpURLConnection connection=(HttpURLConnection)URI.create(urlString).toURL().openConnection();
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type","application/json");
                connection.setRequestProperty("User-Agent","ClientDetectorExtra");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setDoOutput(true);
                try(OutputStream os=connection.getOutputStream()){
                    os.write(json.getBytes(StandardCharsets.UTF_8));
                }
                connection.getInputStream().close();
            }catch(Exception e){
                Platform.get().logger().warning("Discord webhook error: "+e.getMessage());
            }
        });
    }
}
