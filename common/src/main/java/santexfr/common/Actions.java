package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Logique commune des sanctions : récidive (kicks répétés) et choix des actions à appliquer. */
public final class Actions{
    private static final Map<UUID,Deque<Long>> recentKicks=new ConcurrentHashMap<>();

    private Actions(){}

    /** Enregistre un kick et renvoie le nombre de kicks dans la fenêtre de récidive. */
    public static int recordKick(@NotNull UUID player,int windowMinutes){
        final long now=System.currentTimeMillis();
        final long since=now-windowMinutes*60_000L;
        final Deque<Long> kicks=recentKicks.computeIfAbsent(player,k->new ConcurrentLinkedDeque<>());
        kicks.addLast(now);
        while(!kicks.isEmpty()&&kicks.peekFirst()<since)kicks.pollFirst();
        return kicks.size();
    }

    public static void resetKicks(@NotNull UUID player){
        recentKicks.remove(player);
    }

    /** true si la liste contient une action KICK. */
    public static boolean containsKick(@NotNull List<String> actions){
        return actions.stream().anyMatch(a->a.trim().toUpperCase().startsWith("KICK"));
    }
}
