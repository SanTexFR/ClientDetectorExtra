package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Ce que chaque plateforme (Paper, Velocity, Fabric) fournit au code commun.
 * La plateforme active est enregistrée au démarrage avec {@link #set(Platform)}.
 */
public interface Platform{
    @NotNull Logger logger();

    /** Dossier de données du plugin/mod (config, historique, exports...). */
    @NotNull File dataFolder();

    /** Réglages actuels (relus à chaque reload). */
    @NotNull Settings settings();

    /** Exécute une tâche hors du thread principal. */
    void runAsync(@NotNull Runnable task);

    /** Nom simplifié d'un brand ("lunarclient:v2.1" -> "Lunar Client"), selon les alias de la config. */
    @NotNull String baseBrand(@NotNull String rawBrand);

    /** Un joueur connecté, vu par le code commun (tableau de bord, nettoyage des sessions). */
    record PlayerInfo(@NotNull UUID id,@NotNull String name,@NotNull String brand,boolean bedrock,@NotNull String server){}

    /** Joueurs connectés ; appelable hors du thread principal. */
    default @NotNull List<PlayerInfo> onlinePlayers(){
        return List.of();
    }

    /** Oublie les données de session des joueurs qui ne sont plus connectés (ex : déconnexion pendant la configuration). */
    default void sweep(@NotNull Set<UUID> online){}

    /** Historique actif, ou null s'il est désactivé ou pas encore connecté. */
    default @Nullable HistoryManager history(){
        return HistoryService.get();
    }

    /** Message de langue en texte brut, sans couleurs (webhooks Discord). */
    default @NotNull String plainMessage(@NotNull String key){
        return key;
    }

    /** Log détaillé, seulement si "debug: true". */
    default void debug(@NotNull String message){
        if(settings().debug)logger().info("[DEBUG] "+message);
    }

    //PLATEFORME ACTIVE
    final class Holder{
        private static volatile Platform current;

        private Holder(){}
    }

    static void set(@NotNull Platform platform){
        Holder.current=platform;
    }

    static @NotNull Platform get(){
        final Platform p=Holder.current;
        if(p==null)throw new IllegalStateException("ClientDetectorExtra platform not initialized");
        return p;
    }
}
