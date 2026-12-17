package santexfr.common.rules;

import santexfr.common.ConfigSource;

import java.util.*;

/** Config en mémoire pour les tests (chemins "a.b.c"). */
final class MapConfig implements ConfigSource{
    private final Map<String,Object> root=new LinkedHashMap<>();

    MapConfig set(String path,Object value){
        final String[] parts=path.split("\\.");
        Map<String,Object> node=root;
        for(int i=0;i<parts.length-1;i++){
            @SuppressWarnings("unchecked") final Map<String,Object> next=(Map<String,Object>)node.computeIfAbsent(parts[i],k->new LinkedHashMap<String,Object>());
            node=next;
        }
        node.put(parts[parts.length-1],value);
        return this;
    }

    private Object get(String path){
        Object node=root;
        for(final String part:path.split("\\.")){
            if(!(node instanceof Map<?,?> m))return null;
            node=m.get(part);
        }
        return node;
    }

    @Override public boolean getBoolean(String path,boolean def){return get(path) instanceof Boolean b?b:def;}
    @Override public int getInt(String path,int def){return get(path) instanceof Integer i?i:def;}
    @Override public String getString(String path,String def){final Object o=get(path);return o==null||o instanceof Map||o instanceof List?def:String.valueOf(o);}
    @Override public List<String> getStringList(String path){final Object o=get(path);if(!(o instanceof List<?> l))return List.of();final List<String> out=new ArrayList<>();for(final Object e:l)out.add(String.valueOf(e));return out;}
    @Override public Set<String> getKeys(String path){return get(path) instanceof Map<?,?> m?new LinkedHashSet<>(m.keySet().stream().map(String::valueOf).toList()):Set.of();}
    @Override @SuppressWarnings("unchecked") public List<Map<?,?>> getMapList(String path){return get(path) instanceof List<?> l?(List<Map<?,?>>)(List<?>)l:List.of();}
}
