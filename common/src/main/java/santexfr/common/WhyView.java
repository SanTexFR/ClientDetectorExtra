package santexfr.common;

import org.jetbrains.annotations.NotNull;
import santexfr.common.HistoryViews.Line;
import santexfr.common.HistoryViews.Messages;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.util.*;

/**
 * Réponse de /cdetect why : ce qu'on sait du joueur (brand, canaux, mods, sonde), son verdict et son score,
 * les règles déclenchées pendant la session, et celles qui correspondraient maintenant sans s'être déclenchées
 * (permission de contournement, règle ajoutée par un reload...).
 */
public final class WhyView{
    private WhyView(){}

    public static @NotNull List<Line> why(@NotNull Messages m,@NotNull UUID id,@NotNull String name,@NotNull RuleContext ctx){
        final Settings st=Platform.get().settings();
        final List<Line> lines=new ArrayList<>();
        final String none=m.raw("why-none-value");
        lines.add(new Line(m.raw("prefix")+m.raw("why-header"),"%player%",name));
        lines.add(new Line(m.raw("why-brand"),"%brand%",ctx.brand().isEmpty()?none:ctx.brand(),
                "%is_bedrock%",m.raw(ctx.bedrock()?"bool-yes":"bool-no")));
        final List<String> channels=new ArrayList<>(ctx.namespaces());
        Collections.sort(channels);
        lines.add(new Line(m.raw("why-channels"),"%channels%",channels.isEmpty()?none:String.join(", ",channels)));
        lines.add(new Line(m.raw("why-mods"),"%mods%",ctx.mods().isEmpty()?none:String.join(", ",ctx.mods())));
        lines.add(new Line(m.raw("why-probe"),"%probe%",ctx.probe()==null?m.raw("why-probe-none")
                :ctx.probe().name().toLowerCase(Locale.ROOT)));

        final VerdictStore.Level level=VerdictStore.get(id);
        final List<String> reasons=VerdictStore.reasons(id);
        lines.add(new Line(m.raw("why-verdict")
                .replace("%verdict%",m.raw("verdict-"+level.name().toLowerCase(Locale.ROOT))),
                "%reasons%",reasons.isEmpty()?none:String.join(", ",reasons),
                "%score%",String.valueOf(RuleEngine.score(id)),"%threshold%",String.valueOf(st.riskThreshold)));

        lines.add(new Line(m.raw("why-rules-header")));
        final List<RuleEngine.Match> fired=RuleEngine.fired(id);
        final Set<String> firedNames=new HashSet<>();
        for(final RuleEngine.Match match:fired){
            firedNames.add(match.rule().name);
            lines.add(new Line(m.raw("why-rule-line").replace("%flags%",flags(m,match.rule(),st)),
                    "%rule%",match.rule().name,"%reason%",match.rule().reason,"%detail%",match.detail()));
        }
        if(fired.isEmpty())lines.add(new Line(m.raw("why-no-rule")));

        //Règles qui correspondent maintenant mais ne se sont pas déclenchées
        final List<RuleEngine.Match> now=new ArrayList<>();
        for(final RuleEngine.Match match:RuleEngine.test(st.rules,ctx,RuleEngine.Phase.PROBE))
            if(!firedNames.contains(match.rule().name))now.add(match);
        if(!now.isEmpty()){
            lines.add(new Line(m.raw("why-pending-header")));
            for(final RuleEngine.Match match:now)
                lines.add(new Line(m.raw("why-rule-line").replace("%flags%",flags(m,match.rule(),st)),
                        "%rule%",match.rule().name,"%reason%",match.rule().reason,"%detail%",match.detail()));
        }
        return lines;
    }

    /** Mentions ajoutées à une règle : observation, sanction, points de risque. */
    private static @NotNull String flags(@NotNull Messages m,@NotNull Rule rule,@NotNull Settings st){
        final StringBuilder sb=new StringBuilder();
        if(rule.observing())sb.append(m.raw("why-flag-observe"));
        else if(rule.punish&&st.blacklistEnabled)sb.append(m.raw("why-flag-punish"));
        if(rule.score>0)sb.append(m.raw("why-flag-score").replace("%points%",String.valueOf(rule.score)));
        return sb.toString();
    }
}
