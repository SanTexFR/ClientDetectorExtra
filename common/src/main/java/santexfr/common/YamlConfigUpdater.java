package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.representer.Representer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Mise à jour automatique d'un fichier YAML (Velocity, Fabric) : les clés présentes dans le fichier par défaut
 * mais absentes du fichier de l'utilisateur sont ajoutées, avec leurs commentaires, à leur place.
 * Les valeurs et commentaires de l'utilisateur sont conservés. L'ancien fichier est copié dans config.old.yml.
 */
public final class YamlConfigUpdater{
    /** Sections dont le contenu appartient à l'utilisateur : on n'y ajoute jamais de clés. */
    private static final List<String> USER_SECTIONS=List.of("brand-aliases","blacklist.graduated.steps");

    private YamlConfigUpdater(){}

    /** @return les clés ajoutées (vide si rien à faire) */
    public static @NotNull List<String> update(@NotNull File file,@NotNull InputStream defaults)throws IOException{
        if(!file.exists())return List.of();
        final Yaml yaml=yaml();
        final Node user;
        final Node def;
        try(Reader r=Files.newBufferedReader(file.toPath(),StandardCharsets.UTF_8)){
            user=yaml.compose(r);
        }
        try(Reader r=new InputStreamReader(defaults,StandardCharsets.UTF_8)){
            def=yaml.compose(r);
        }
        if(!(user instanceof MappingNode userMap)||!(def instanceof MappingNode defMap))return List.of();

        final List<String> added=new ArrayList<>();
        merge(userMap,defMap,"",added);
        if(added.isEmpty())return added;

        Files.copy(file.toPath(),new File(file.getParentFile(),"config.old.yml").toPath(),StandardCopyOption.REPLACE_EXISTING);
        try(Writer w=Files.newBufferedWriter(file.toPath(),StandardCharsets.UTF_8)){
            yaml.serialize(userMap,w);
        }
        return added;
    }

    /** Texte YAML mis à jour (pour les tests), ou null si rien n'a changé. */
    static String updateText(@NotNull String userText,@NotNull String defaultText,@NotNull List<String> added){
        final Yaml yaml=yaml();
        final Node user=yaml.compose(new StringReader(userText));
        final Node def=yaml.compose(new StringReader(defaultText));
        if(!(user instanceof MappingNode userMap)||!(def instanceof MappingNode defMap))return null;
        merge(userMap,defMap,"",added);
        if(added.isEmpty())return null;
        final StringWriter out=new StringWriter();
        yaml.serialize(userMap,out);
        return out.toString();
    }

    private static void merge(@NotNull MappingNode user,@NotNull MappingNode def,@NotNull String path,@NotNull List<String> added){
        final List<NodeTuple> userTuples=user.getValue();
        int insertAt=0;
        for(final NodeTuple dt:def.getValue()){
            final String key=key(dt);
            if(key==null)continue;
            final int index=indexOf(userTuples,key);
            if(index<0){
                userTuples.add(Math.min(insertAt,userTuples.size()),dt);
                added.add(path+key);
                insertAt++;
                continue;
            }
            insertAt=index+1;
            final String child=path+key;
            if(USER_SECTIONS.contains(child))continue;
            if(userTuples.get(index).getValueNode() instanceof MappingNode um&&dt.getValueNode() instanceof MappingNode dm){
                merge(um,dm,child+".",added);
            }
        }
        user.setValue(userTuples);
    }

    private static int indexOf(@NotNull List<NodeTuple> tuples,@NotNull String key){
        for(int i=0;i<tuples.size();i++)if(key.equals(key(tuples.get(i))))return i;
        return -1;
    }

    private static String key(@NotNull NodeTuple tuple){
        return tuple.getKeyNode() instanceof ScalarNode s?s.getValue():null;
    }

    private static @NotNull Yaml yaml(){
        final LoaderOptions loader=new LoaderOptions();
        loader.setProcessComments(true);
        final DumperOptions dumper=new DumperOptions();
        dumper.setProcessComments(true);
        dumper.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        dumper.setIndent(2);
        dumper.setIndicatorIndent(2);
        dumper.setIndentWithIndicator(true);
        dumper.setWidth(4096);
        dumper.setSplitLines(false);
        dumper.setAllowUnicode(true);
        return new Yaml(new SafeConstructor(loader),new Representer(dumper),dumper,loader);
    }
}
