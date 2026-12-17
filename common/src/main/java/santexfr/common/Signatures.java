package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Signatures de triche téléchargées (clients, mods, clés de sonde), pour suivre les nouveaux cheats sans republier
 * le plugin. Une copie est gardée dans signatures-cache.txt pour démarrer hors ligne.
 * <p>
 * Format (texte, une valeur par ligne) :
 * <pre>
 * # commentaire
 * version: 3
 * [brands]
 * meteor
 * [mods]
 * wurst
 * [probe-keys]
 * key.meteor-client.open-gui=Meteor Client
 * </pre>
 * Les valeurs ne s'ajoutent qu'aux règles qui contiennent "@remote", et seulement comme mots-clés (jamais de regex).
 * Un mot-clé trop court ou qui toucherait un client légitime (vanilla, fabric, lunar...) est refusé : un fichier
 * distant corrompu ne doit pas pouvoir sanctionner tout le serveur.
 */
public final class Signatures{
    public static final String DEFAULT_URL="https://raw.githubusercontent.com/SanTexFR/ClientDetectorExtra/main/signatures.txt";
    private static final int MAX_BYTES=256*1024;
    private static final int MAX_ENTRIES=500;
    private static final Pattern KEYWORD=Pattern.compile("[a-z0-9][a-z0-9 ._+-]{2,63}");
    private static final Pattern PROBE_KEY=Pattern.compile("(keybind:)?[A-Za-z0-9_.-]{3,128}");
    /** Clients légitimes qu'un mot-clé distant ne doit jamais toucher. */
    private static final List<String> PROTECTED=List.of("vanilla","minecraft","fabric","forge","neoforge","quilt","lunarclient",
            "lunar","feather","badlion","labymod","optifine","geyser","floodgate","essential","pvplounce","salwyrr");

    /** Contenu lu et validé. */
    public record Data(int version,@NotNull List<String> brands,@NotNull List<String> mods,@NotNull Map<String,String> probeKeys){
        static final Data EMPTY=new Data(0,List.of(),List.of(),Map.of());
    }

    private static volatile Data data=Data.EMPTY;
    private static volatile long lastUpdate;

    private Signatures(){}

    public static @NotNull List<String> brands(){
        return data.brands();
    }

    public static @NotNull List<String> mods(){
        return data.mods();
    }

    public static @NotNull Data current(){
        return data;
    }

    /** Remplace les signatures (tests). */
    static void set(@NotNull Data next){
        data=next;
    }

    /** Dernière mise à jour réussie (millisecondes), 0 si jamais. */
    public static long lastUpdate(){
        return lastUpdate;
    }

    /** Clés de sonde de la config, puis celles téléchargées qui n'y sont pas déjà. */
    public static @NotNull LinkedHashMap<String,String> probeKeys(@NotNull Settings st){
        final LinkedHashMap<String,String> keys=new LinkedHashMap<>(st.signProbeKeys);
        if(st.signaturesEnabled)data.probeKeys().forEach(keys::putIfAbsent);
        return keys;
    }

    /** Lit le cache puis programme les téléchargements (appelé par {@link CommonServices}). */
    static void start(@NotNull Settings st){
        if(!st.signaturesEnabled){
            data=Data.EMPTY;
            return;
        }
        Tasks.once("signatures-cache",Signatures::loadCache,0);
        final long period=st.signaturesRefreshHours*3_600_000L;
        Tasks.every("signatures",()->refresh(st.signaturesUrl),5_000L,period);
    }

    private static void loadCache(){
        final File file=cacheFile();
        if(!file.isFile()||data.version()>0)return;
        try{
            final Data cached=parse(Files.readString(file.toPath(),StandardCharsets.UTF_8));
            if(cached!=null&&data.version()==0)data=cached;
        }catch(IOException e){
            Platform.get().debug("Cache des signatures illisible : "+e.getMessage());
        }
    }

    /** Télécharge et applique le fichier ; garde l'ancien en cas d'erreur. */
    static void refresh(@NotNull String url){
        if(!url.startsWith("https://")){
            Platform.get().logger().warning("signatures.url doit commencer par https:// : "+url);
            return;
        }
        try{
            final String text=download(url);
            final Data next=parse(text);
            if(next==null){
                Platform.get().logger().warning("Fichier de signatures invalide, ignoré ("+url+").");
                return;
            }
            final boolean changed=next.version()!=data.version();
            data=next;
            lastUpdate=System.currentTimeMillis();
            Files.writeString(cacheFile().toPath(),text,StandardCharsets.UTF_8);
            if(changed)Platform.get().logger().info("Signatures mises à jour (version "+next.version()+") : "
                    +next.brands().size()+" client(s), "+next.mods().size()+" mod(s), "+next.probeKeys().size()+" clé(s) de sonde.");
        }catch(IOException e){
            Platform.get().debug("Téléchargement des signatures impossible : "+e.getMessage());
        }
    }

    private static @NotNull String download(@NotNull String url)throws IOException{
        final HttpURLConnection c=(HttpURLConnection)URI.create(url).toURL().openConnection();
        c.setRequestProperty("User-Agent","ClientDetectorExtra");
        c.setConnectTimeout(5000);
        c.setReadTimeout(10000);
        c.setInstanceFollowRedirects(true);
        try{
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream()){
                final byte[] bytes=in.readNBytes(MAX_BYTES+1);
                if(bytes.length>MAX_BYTES)throw new IOException("fichier trop gros");
                return new String(bytes,StandardCharsets.UTF_8);
            }
        }finally{
            c.disconnect();
        }
    }

    /** Lit et valide le contenu ; null s'il n'a pas de "version:" valide. Les lignes invalides sont ignorées. */
    public static @Nullable Data parse(@NotNull String text){
        int version=-1;
        String section="";
        final Set<String> brands=new LinkedHashSet<>(),mods=new LinkedHashSet<>();
        final Map<String,String> keys=new LinkedHashMap<>();
        for(String line:text.split("\\R")){
            line=line.strip();
            if(line.isEmpty()||line.startsWith("#"))continue;
            if(line.startsWith("[")&&line.endsWith("]")){
                section=line.substring(1,line.length()-1).trim().toLowerCase(Locale.ROOT);
                continue;
            }
            if(section.isEmpty()){
                if(line.toLowerCase(Locale.ROOT).startsWith("version:")){
                    try{
                        version=Integer.parseInt(line.substring(8).trim());
                    }catch(NumberFormatException ignored){}
                }
                continue;
            }
            switch(section){
                case "brands"->{
                    final String k=keyword(line);
                    if(k!=null&&brands.size()<MAX_ENTRIES)brands.add(k);
                }
                case "mods"->{
                    final String k=keyword(line);
                    if(k!=null&&mods.size()<MAX_ENTRIES)mods.add(k);
                }
                case "probe-keys"->{
                    final int eq=line.indexOf('=');
                    final String key=(eq>0?line.substring(0,eq):line).trim();
                    final String name=Sanitize.brand(eq>0?line.substring(eq+1):key);
                    if(PROBE_KEY.matcher(key).matches()&&!name.isEmpty()&&keys.size()<MAX_ENTRIES)
                        keys.put(key,name.length()>64?name.substring(0,64):name);
                }
                default->{}
            }
        }
        if(version<0)return null;
        return new Data(version,List.copyOf(brands),List.copyOf(mods),Collections.unmodifiableMap(keys));
    }

    /** Mot-clé accepté, en minuscules ; null s'il est invalide ou toucherait un client légitime. */
    static @Nullable String keyword(@NotNull String raw){
        final String k=raw.strip().toLowerCase(Locale.ROOT);
        if(!KEYWORD.matcher(k).matches())return null;
        for(final String legit:PROTECTED)if(legit.contains(k)||k.contains(legit))return null;
        return k;
    }

    private static @NotNull File cacheFile(){
        return new File(Platform.get().dataFolder(),"signatures-cache.txt");
    }
}
