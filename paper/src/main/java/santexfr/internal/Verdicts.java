package santexfr.internal;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.VerdictStore;

import java.util.List;

/** Accès Paper aux verdicts (stockés dans le code commun, par UUID). */
public final class Verdicts{
    private Verdicts(){}

    public static void flag(@NotNull Player p,@NotNull VerdictStore.Level level,@NotNull String reason){
        VerdictStore.flag(p.getUniqueId(),level,reason);
        ClientDetectorExtra.getInstance().debug("Verdict de "+p.getName()+" : "+get(p)+" ("+reason+")");
    }

    public static @NotNull VerdictStore.Level get(@NotNull Player p){
        return VerdictStore.get(p.getUniqueId());
    }

    public static @NotNull List<String> reasons(@NotNull Player p){
        return VerdictStore.reasons(p.getUniqueId());
    }

    /** Verdict traduit et coloré (clé de langue verdict-clean, verdict-suspect...). */
    public static @NotNull String display(@NotNull Player p){
        return ClientDetectorExtra.getInstance().getRawMessage("verdict-"+get(p).name().toLowerCase());
    }
}
