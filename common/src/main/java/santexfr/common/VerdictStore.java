package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verdict de chaque joueur connecté, qui résume brand, canaux et sonde en une seule ligne.
 * Le verdict ne fait que monter pendant la session (CLEAN < PROTECTED < SUSPECT < CHEAT), avec les raisons associées.
 */
public final class VerdictStore{
    public enum Level{CLEAN,PROTECTED,SUSPECT,CHEAT}

    private record State(@NotNull Level level,@NotNull Set<String> reasons){}

    private static final Map<UUID,State> states=new ConcurrentHashMap<>();

    private VerdictStore(){}

    /** Monte le verdict du joueur si le niveau est plus grave, et ajoute la raison. */
    public static void flag(@NotNull UUID player,@NotNull Level level,@NotNull String reason){
        states.compute(player,(k,old)->{
            final Set<String> reasons=old==null?new LinkedHashSet<>():old.reasons();
            reasons.add(reason);
            final Level next=old==null||level.ordinal()>old.level().ordinal()?level:old.level();
            return new State(next,reasons);
        });
    }

    public static @NotNull Level get(@NotNull UUID player){
        final State s=states.get(player);
        return s==null?Level.CLEAN:s.level();
    }

    public static @NotNull List<String> reasons(@NotNull UUID player){
        final State s=states.get(player);
        return s==null?List.of():List.copyOf(s.reasons());
    }

    public static void clear(@NotNull UUID player){
        states.remove(player);
    }

    public static void retain(@NotNull Set<UUID> online){
        states.keySet().retainAll(online);
    }
}
