package santexfr.common.rules;

import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Évalue les règles au fil de ce qu'on apprend sur un joueur :
 * <ul>
 *   <li>{@link Phase#JOIN} : brand connu ;</li>
 *   <li>{@link Phase#MODS} : canaux connus (quelques secondes après la connexion) ;</li>
 *   <li>{@link Phase#PROBE} : résultat de la sonde par panneau connu.</li>
 * </ul>
 * Une règle ne se déclenche qu'une fois par session et par joueur.
 */
public final class RuleEngine{
    public enum Phase{JOIN,MODS,PROBE}

    /** Règle déclenchée, avec ce qui l'a déclenchée. */
    public record Match(@NotNull Rule rule,@NotNull String detail){}

    private static final Map<UUID,Set<String>> fired=new ConcurrentHashMap<>();

    private RuleEngine(){}

    /** Règles qui correspondent maintenant et ne s'étaient pas encore déclenchées pour ce joueur. */
    public static @NotNull List<Match> evaluate(@NotNull UUID player,@NotNull List<Rule> rules,@NotNull RuleContext ctx,@NotNull Phase phase){
        final Set<String> done=fired.computeIfAbsent(player,k->ConcurrentHashMap.newKeySet());
        final List<Match> matches=new ArrayList<>();
        for(final Match m:test(rules,ctx,phase)){
            if(done.add(m.rule().name))matches.add(m);
        }
        return matches;
    }

    /** Teste les règles sans rien mémoriser (pour /cdetect test). */
    public static @NotNull List<Match> test(@NotNull List<Rule> rules,@NotNull RuleContext ctx,@NotNull Phase phase){
        final List<Match> matches=new ArrayList<>();
        for(final Rule rule:rules){
            if(!rule.enabled||!available(rule,phase))continue;
            final String detail=rule.match(ctx);
            if(detail!=null)matches.add(new Match(rule,detail));
        }
        return matches;
    }

    /** Une règle n'est évaluée qu'une fois les informations dont elle a besoin disponibles. */
    private static boolean available(@NotNull Rule rule,@NotNull Phase phase){
        if(rule.needsProbe())return phase==Phase.PROBE;
        if(rule.needsMods())return phase!=Phase.JOIN;
        return true;
    }

    public static void clear(@NotNull UUID player){
        fired.remove(player);
    }
}
