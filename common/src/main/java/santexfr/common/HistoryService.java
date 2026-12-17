package santexfr.common;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Démarre/arrête l'historique pour les plateformes sans planificateur dédié (Velocity, Fabric) :
 * écriture groupée toutes les 3 secondes et nettoyage des vieilles entrées au démarrage.
 */
public final class HistoryService{
    private static volatile HistoryManager manager;
    private static ScheduledExecutorService executor;

    private HistoryService(){}

    public static @Nullable HistoryManager get(){
        return manager;
    }

    /** (Re)démarre l'historique selon les réglages actuels. */
    public static void start(){
        //La connexion à la base (jusqu'à 5 s si elle ne répond pas) ne doit pas bloquer le thread qui recharge
        Platform.get().runAsync(HistoryService::startNow);
    }

    private static synchronized void startNow(){
        stop();
        final Platform platform=Platform.get();
        final Settings st=platform.settings();
        if(!st.historyEnabled)return;
        final HistoryManager hm=new HistoryManager(platform);
        if(!hm.init())return;
        manager=hm;
        executor=Executors.newSingleThreadScheduledExecutor(r->{
            final Thread t=new Thread(r,"ClientDetectorExtra-History");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(hm::flush,3,3,TimeUnit.SECONDS);
        if(st.historyRetentionDays>0){
            final int days=st.historyRetentionDays;
            executor.execute(()->{
                final int removed=hm.purge(System.currentTimeMillis()-days*86_400_000L);
                if(removed>0)platform.logger().info("Historique : "+removed+" entrée(s) de plus de "+days+" jours supprimée(s).");
            });
        }
    }

    public static synchronized void stop(){
        if(executor!=null){
            executor.shutdown();
            executor=null;
        }
        final HistoryManager old=manager;
        manager=null;
        if(old!=null)old.close();
    }
}
