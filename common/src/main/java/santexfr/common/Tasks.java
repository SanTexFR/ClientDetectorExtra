package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tâches de fond du code commun (signatures, résumé Discord, nettoyage des sessions), sur un seul thread démon.
 * Jamais sur le thread du serveur : une tâche qui doit toucher au jeu passe par la plateforme.
 */
public final class Tasks{
    private static ScheduledExecutorService executor;
    private static final List<ScheduledFuture<?>> running=new ArrayList<>();

    private Tasks(){}

    private static synchronized @NotNull ScheduledExecutorService executor(){
        if(executor==null||executor.isShutdown()){
            executor=Executors.newSingleThreadScheduledExecutor(r->{
                final Thread t=new Thread(r,"ClientDetectorExtra-Tasks");
                t.setDaemon(true);
                return t;
            });
        }
        return executor;
    }

    /** Tâche répétée ; une exception est journalisée sans arrêter les exécutions suivantes. */
    public static synchronized void every(@NotNull String name,@NotNull Runnable task,long initialDelayMs,long periodMs){
        running.add(executor().scheduleWithFixedDelay(()->safe(name,task),initialDelayMs,periodMs,TimeUnit.MILLISECONDS));
    }

    public static synchronized void once(@NotNull String name,@NotNull Runnable task,long delayMs){
        running.add(executor().schedule(()->safe(name,task),delayMs,TimeUnit.MILLISECONDS));
    }

    /** Annule toutes les tâches (reload, arrêt). */
    public static synchronized void cancelAll(){
        for(final ScheduledFuture<?> f:running)f.cancel(false);
        running.clear();
    }

    /** Arrête le thread (arrêt du serveur). */
    public static synchronized void shutdown(){
        cancelAll();
        if(executor!=null){
            executor.shutdownNow();
            executor=null;
        }
    }

    private static void safe(@NotNull String name,@NotNull Runnable task){
        try{
            task.run();
        }catch(Throwable t){
            Platform.get().logger().warning("Tâche "+name+" : "+t);
        }
    }
}
