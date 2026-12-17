package santexfr.fabric;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.HistoryViews;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Messages de lang/*.yml (partagés avec Paper et Velocity). Le MiniMessage est converti en texte Minecraft
 * via JSON ; en cas d'échec, on retombe sur les codes couleur classiques.
 */
public final class FabricMessages implements HistoryViews.Messages{
    private static final String[] LANGUAGES={"fr","en","es","de","pt"};
    private static final MiniMessage MM=MiniMessage.miniMessage();

    private final ClientDetectorFabric plugin;
    //Remplacée d'un bloc au rechargement : les threads qui lisent pendant un reload voient l'ancienne ou la nouvelle
    private volatile Map<String,Object> messages=Map.of();

    FabricMessages(@NotNull ClientDetectorFabric plugin){
        this.plugin=plugin;
    }

    void load(String language){
        final Map<String,Object> messages=new HashMap<>();
        final String lang=language==null?"fr":language.toLowerCase(Locale.ROOT);
        final String resource=List.of(LANGUAGES).contains(lang)?lang:"fr";
        //Valeurs du jar d'abord : un ancien fichier de langue reçoit ainsi les nouvelles clés
        try(InputStream in=getClass().getClassLoader().getResourceAsStream("lang/"+resource+".yml")){
            if(in!=null)messages.putAll(section(new InputStreamReader(in,StandardCharsets.UTF_8)));
        }catch(IOException ignored){}
        try{
            for(final String l:LANGUAGES){
                final File f=new File(plugin.dataFolder(),"lang/"+l+".yml");
                if(!f.exists())plugin.copyResource("lang/"+l+".yml",f);
            }
            final File file=new File(plugin.dataFolder(),"lang/"+lang+".yml");
            if(file.exists()){
                try(Reader reader=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
                    messages.putAll(section(reader));
                }
            }
        }catch(IOException|RuntimeException e){
            plugin.logger().warning("Impossible de lire les fichiers de langue : "+e.getMessage());
        }
        this.messages=messages;
    }

    private static Map<String,Object> section(Reader reader){
        final Object loaded=new Yaml().load(reader);
        if(loaded instanceof Map<?,?> root&&root.get("messages") instanceof Map<?,?> msgs){
            final Map<String,Object> out=new HashMap<>();
            for(final Map.Entry<?,?> e:msgs.entrySet())out.put(String.valueOf(e.getKey()),e.getValue());
            return out;
        }
        return Map.of();
    }

    /** Texte MiniMessage brut d'une clé. */
    @Override
    public @NotNull String raw(@NotNull String key){
        final Object o=messages.get(key);
        return o==null?"<red>Missing msg: "+key:String.valueOf(o);
    }

    /** Lignes d'une clé de type liste (ex : help). */
    @Override
    public @NotNull List<String> rawList(@NotNull String key){
        final Object o=messages.get(key);
        if(!(o instanceof List<?> l))return List.of(raw(key));
        final List<String> out=new ArrayList<>();
        for(final Object e:l)out.add(String.valueOf(e));
        return out;
    }

    /** Retire les balises MiniMessage d'un texte. */
    public @NotNull String strip(@NotNull String raw){
        return MM.stripTags(raw);
    }

    /** Texte sans couleurs (pour Discord). */
    public @NotNull String plain(@NotNull String key){
        return MM.stripTags(raw(key));
    }

    /**
     * Message avec placeholders ("%player%", valeur, ...). Les valeurs sont échappées : un brand ou un pseudo
     * ne peut pas injecter de balises MiniMessage.
     */
    public @NotNull Component get(@NotNull String key,boolean prefixed,@NotNull String... placeholders){
        return format((prefixed?raw("prefix"):"")+raw(key),placeholders);
    }

    public @NotNull Component format(@NotNull String raw,@NotNull String... placeholders){
        String text=raw;
        for(int i=0;i+1<placeholders.length;i+=2)text=text.replace(placeholders[i],MM.escapeTags(placeholders[i+1]));
        final var adventure=MM.deserialize(text);
        try{
            return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(GsonComponentSerializer.gson().serialize(adventure))).getOrThrow();
        }catch(RuntimeException e){
            return Component.literal(LegacyComponentSerializer.legacySection().serialize(adventure));
        }
    }
}
