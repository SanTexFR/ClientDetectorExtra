package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Canaux (espaces de noms) déjà vus, enregistrés dans known-namespaces.txt, pour l'alerte "nouveau mod".
 * Au premier démarrage (fichier absent), on apprend sans alerter.
 */
public final class KnownNamespaces{
    private static final Set<String> known=ConcurrentHashMap.newKeySet();
    private static volatile boolean loaded;
    private static volatile boolean learning;

    private KnownNamespaces(){}

    private static synchronized void load(){
        if(loaded)return;
        loaded=true;
        final File file=file();
        learning=!file.exists();
        if(learning)return;
        try{
            for(final String line:Files.readAllLines(file.toPath(),StandardCharsets.UTF_8))
                if(!line.isBlank())known.add(line.trim().toLowerCase(Locale.ROOT));
        }catch(IOException e){
            Platform.get().logger().warning("Lecture de known-namespaces.txt impossible : "+e.getMessage());
        }
    }

    private static File file(){
        return new File(Platform.get().dataFolder(),"known-namespaces.txt");
    }

    /**
     * Enregistre les canaux d'un joueur.
     * @return ceux qui n'avaient jamais été vus (vide pendant l'apprentissage du premier démarrage)
     */
    public static @NotNull List<String> register(@NotNull Collection<String> namespaces){
        load();
        final List<String> fresh=new ArrayList<>();
        for(final String ns:namespaces)if(known.add(ns.toLowerCase(Locale.ROOT)))fresh.add(ns);
        if(fresh.isEmpty())return List.of();
        if(!learning)DiscordSummary.onNewMods(fresh);
        Platform.get().runAsync(()->{
            try{
                final List<String> all=new ArrayList<>(known);
                Collections.sort(all);
                Files.write(file().toPath(),all,StandardCharsets.UTF_8);
            }catch(IOException e){
                Platform.get().logger().warning("Écriture de known-namespaces.txt impossible : "+e.getMessage());
            }
        });
        return learning?List.of():fresh;
    }
}
