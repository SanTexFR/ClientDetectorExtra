package santexfr.internal;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verdict de chaque joueur connecté, qui résume brand, canaux et sonde en une seule ligne.
 * Le verdict ne fait que monter pendant la session (CLEAN < PROTECTED < SUSPECT < CHEAT), avec les raisons associées.
 */
public final class Verdicts{
    public enum Level{CLEAN,PROTECTED,SUSPECT,CHEAT}

    private record State(@NotNull Level level,@NotNull Set<String> reasons){}

    private static final Map<UUID,State> states=new ConcurrentHashMap<>();

    private Verdicts(){}

    /** Monte le verdict du joueur si le niveau est plus grave, et ajoute la raison. */
    public static void flag(@NotNull Player p,@NotNull Level level,@NotNull String reason){
        states.compute(p.getUniqueId(),(k,old)->{
            final Set<String> reasons=old==null?new LinkedHashSet<>():old.reasons();
            reasons.add(reason);
            final Level next=old==null||level.ordinal()>old.level().ordinal()?level:old.level();
            return new State(next,reasons);
        });
        ClientDetectorExtra.getInstance().debug("Verdict de "+p.getName()+" : "+get(p)+" ("+reason+")");
    }

    public static @NotNull Level get(@NotNull Player p){
        final State s=states.get(p.getUniqueId());
        return s==null?Level.CLEAN:s.level();
    }

    public static @NotNull List<String> reasons(@NotNull Player p){
        final State s=states.get(p.getUniqueId());
        return s==null?List.of():List.copyOf(s.reasons());
    }

    public static void clear(@NotNull UUID uuid){
        states.remove(uuid);
    }

    /** Verdict traduit et coloré (clé de langue verdict-clean, verdict-suspect...). */
    public static @NotNull String display(@NotNull Player p){
        return ClientDetectorExtra.getInstance().getRawMessage("verdict-"+get(p).name().toLowerCase());
    }
}
