package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.io.File;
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
