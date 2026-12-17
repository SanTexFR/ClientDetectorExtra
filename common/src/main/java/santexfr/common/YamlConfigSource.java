package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Config lue depuis des Map imbriquées (YAML chargé par SnakeYAML), pour les plateformes sans API de config. */
public final class YamlConfigSource implements ConfigSource{
    private final Map<?,?> root;

    public YamlConfigSource(@Nullable Map<?,?> root){
        this.root=root==null?Map.of():root;
    }

    private @Nullable Object get(@NotNull String path){
        Object node=root;
        for(final String part:path.split("\\.")){
            if(!(node instanceof Map<?,?> m))return null;
            node=m.get(part);
        }
        return node;
    }

    @Override
    public boolean getBoolean(@NotNull String path,boolean def){
        final Object o=get(path);
        return o instanceof Boolean b?b:o==null?def:Boolean.parseBoolean(String.valueOf(o));
    }

    @Override
    public int getInt(@NotNull String path,int def){
        final Object o=get(path);
        if(o instanceof Number n)return n.intValue();
        try{
            return o==null?def:Integer.parseInt(String.valueOf(o).trim());
        }catch(NumberFormatException e){
            return def;
        }
    }

    @Override
    public @Nullable String getString(@NotNull String path,@Nullable String def){
        final Object o=get(path);
        return o==null||o instanceof Map||o instanceof List?def:String.valueOf(o);
    }

    @Override
    public @NotNull List<String> getStringList(@NotNull String path){
        final Object o=get(path);
        if(!(o instanceof List<?> l))return List.of();
        final List<String> out=new ArrayList<>();
        for(final Object e:l)if(e!=null&&!(e instanceof Map))out.add(String.valueOf(e));
        return out;
    }

    @Override
    public @NotNull List<Map<?,?>> getMapList(@NotNull String path){
        final Object o=get(path);
        if(!(o instanceof List<?> l))return List.of();
        final List<Map<?,?>> out=new ArrayList<>();
        for(final Object e:l)if(e instanceof Map<?,?> m)out.add(m);
        return out;
    }

    @Override
    public @NotNull Set<String> getKeys(@NotNull String path){
        final Object o=get(path);
        if(!(o instanceof Map<?,?> m))return Set.of();
        final Set<String> keys=new LinkedHashSet<>();
        for(final Object k:m.keySet())keys.add(String.valueOf(k));
        return keys;
    }
}
