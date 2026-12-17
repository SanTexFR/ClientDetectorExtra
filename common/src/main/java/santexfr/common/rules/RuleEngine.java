package santexfr.common.rules;

import org.jetbrains.annotations.NotNull;
import santexfr.common.VerdictStore;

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
    /** Règles déclenchées pendant la session, dans l'ordre (pour /cdetect why). */
    private static final Map<UUID,List<Match>> history=new ConcurrentHashMap<>();
    /** Score de risque de la session (somme des "score:" des règles déclenchées). */
    private static final Map<UUID,Integer> scores=new ConcurrentHashMap<>();

    private RuleEngine(){}

    /** Règles qui correspondent maintenant et ne s'étaient pas encore déclenchées pour ce joueur. */
    public static @NotNull List<Match> evaluate(@NotNull UUID player,@NotNull List<Rule> rules,@NotNull RuleContext ctx,@NotNull Phase phase){
        final Set<String> done=fired.computeIfAbsent(player,k->ConcurrentHashMap.newKeySet());
        final List<Match> matches=new ArrayList<>();
        for(final Match m:test(rules,ctx,phase)){
            if(done.add(m.rule().name))matches.add(m);
        }
        if(!matches.isEmpty())history.computeIfAbsent(player,k->Collections.synchronizedList(new ArrayList<>())).addAll(matches);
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

    /**
     * Canaux qui justifient une sonde par panneau : un brand vanilla qui déclare des canaux,
     * ou une règle de canaux/mods qui vient de rendre le joueur suspect (ou pire).
     */
    public static boolean suspiciousChannels(@NotNull RuleContext ctx,@NotNull List<Match> justFired){
        if(ctx.brand().toLowerCase(Locale.ROOT).contains("vanilla")&&!ctx.namespaces().isEmpty())return true;
        for(final Match m:justFired)
            if(m.rule().needsMods()&&!m.rule().observing()&&m.rule().verdict.ordinal()>=VerdictStore.Level.SUSPECT.ordinal())return true;
        return false;
    }

    /** Règles déclenchées pour ce joueur pendant la session, dans l'ordre. */
    public static @NotNull List<Match> fired(@NotNull UUID player){
        final List<Match> list=history.get(player);
        if(list==null)return List.of();
        synchronized(list){
            return List.copyOf(list);
        }
    }

    /** Ajoute des points de risque et renvoie le nouveau total. */
    public static int addScore(@NotNull UUID player,int points){
        return scores.merge(player,points,Integer::sum);
    }

    public static int score(@NotNull UUID player){
        return scores.getOrDefault(player,0);
    }

    public static void clear(@NotNull UUID player){
        fired.remove(player);
        history.remove(player);
        scores.remove(player);
    }

    /** Oublie les joueurs qui ne sont plus connectés (déconnexion ratée, par exemple pendant la configuration). */
    public static void retain(@NotNull Set<UUID> online){
        fired.keySet().retainAll(online);
        history.keySet().retainAll(online);
        scores.keySet().retainAll(online);
    }
}
