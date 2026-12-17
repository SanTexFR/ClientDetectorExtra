package santexfr.common;

import org.jetbrains.annotations.NotNull;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleEngine;

import java.util.*;

/**
 * Conséquences d'une règle déclenchée, identiques sur toutes les plateformes : verdict, mode observation,
 * sanction ou alerte, score de risque. Garde aussi les dernières détections (tableau de bord, résumé Discord).
 */
public final class Detections{
    /** Ce que la plateforme fait pour un joueur précis. */
    public interface Sink{
        /** Monte le verdict du joueur (et le partage avec le réseau si besoin). */
        void flag(@NotNull VerdictStore.Level level,@NotNull String reason);

        /** Sanctionne (actions de la blacklist) ; le modèle contient %player% et %brand%. */
        void punish(@NotNull String detail,@NotNull String template);

        /** Prévient le staff ; le modèle (sans préfixe) contient %player% et %brand%. */
        void alert(@NotNull String template,@NotNull String detail);

        /** Message de langue brut, dans le format de la plateforme. */
        @NotNull String raw(@NotNull String key);
    }

    /** Une détection récente. */
    public record Entry(long time,@NotNull String player,@NotNull String rule,@NotNull String detail,@NotNull String outcome){}

    private static final int MAX_LOG=200;
    private static final Deque<Entry> log=new ArrayDeque<>();

    private Detections(){}

    /** Applique les conséquences de chaque règle déclenchée. */
    public static void apply(@NotNull UUID id,@NotNull String player,@NotNull List<RuleEngine.Match> matches,@NotNull Sink sink){
        final Settings st=Platform.get().settings();
        for(final RuleEngine.Match match:matches){
            final Rule rule=match.rule();
            final String detail=match.detail();
            Platform.get().debug("Règle \""+rule.name+"\" déclenchée pour "+player+" : "+detail
                    +(rule.observing()?" (observation)":""));
            final String template=sink.raw("alert-rule").replace("%rule%",rule.name).replace("%reason%",rule.reason);
            final String outcome;
            if(rule.observing()){
                //Observation : ni sanction ni verdict, le staff voit ce que la règle aurait fait
                outcome="observe";
                if(rule.alert||rule.punish)sink.alert(sink.raw("alert-observe")+template,detail);
            }else{
                if(rule.verdict!=VerdictStore.Level.CLEAN)sink.flag(rule.verdict,rule.reason+" ("+detail+")");
                if(rule.punish&&st.blacklistEnabled){
                    outcome="punish";
                    sink.punish(detail,template);
                }else{
                    outcome=rule.alert?"alert":"silent";
                    if(rule.alert)sink.alert(template,detail);
                }
            }
            record(new Entry(System.currentTimeMillis(),player,rule.name,detail,outcome));
            if(rule.score>0&&!rule.observing())addScore(id,player,rule,st,sink);
        }
    }

    /** Ajoute les points de la règle ; au passage du seuil, le joueur devient suspect (et peut être sanctionné). */
    private static void addScore(@NotNull UUID id,@NotNull String player,@NotNull Rule rule,@NotNull Settings st,@NotNull Sink sink){
        final int total=RuleEngine.addScore(id,rule.score);
        if(!st.riskEnabled)return;
        final int before=total-rule.score;
        if(before>=st.riskThreshold||total<st.riskThreshold)return;
        final List<String> names=new ArrayList<>();
        for(final RuleEngine.Match m:RuleEngine.fired(id))if(m.rule().score>0&&!m.rule().observing())names.add(m.rule().name);
        final String detail=total+"/"+st.riskThreshold+" ("+String.join(", ",names)+")";
        Platform.get().debug("Score de risque de "+player+" : "+detail);
        sink.flag(st.riskVerdict,"risk score "+detail);
        record(new Entry(System.currentTimeMillis(),player,"risk-score",detail,st.riskPunish&&st.blacklistEnabled?"punish":"alert"));
        if(st.riskPunish&&st.blacklistEnabled)sink.punish(detail,sink.raw("alert-risk"));
        else sink.alert(sink.raw("alert-risk"),detail);
    }

    private static void record(@NotNull Entry e){
        synchronized(log){
            log.addFirst(e);
            while(log.size()>MAX_LOG)log.removeLast();
        }
        DiscordSummary.onDetection(e.rule());
    }

    /** Dernières détections, la plus récente en premier. */
    public static @NotNull List<Entry> recent(int limit){
        synchronized(log){
            final List<Entry> out=new ArrayList<>(Math.min(limit,log.size()));
            for(final Entry e:log){
                if(out.size()>=limit)break;
                out.add(e);
            }
            return out;
        }
    }
}
