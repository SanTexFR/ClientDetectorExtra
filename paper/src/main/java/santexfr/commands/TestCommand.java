package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.Settings;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.util.*;

/**
 * /cdetect test <brand> [mod1 mod2...] : simule un joueur et affiche les règles qui se déclencheraient,
 * avec leurs conséquences, sans sanctionner personne. Les mods sont aussi utilisés comme canaux.
 */
public final class TestCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("test");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length<2)return false;
        final Settings st=instance.getSettings();

        final String brand=args[1];
        final List<String> mods=args.length>2?Arrays.asList(Arrays.copyOfRange(args,2,args.length)):List.of();
        final Set<String> namespaces=new HashSet<>();
        for(final String m:mods)namespaces.add(m.toLowerCase(Locale.ROOT));

        s.sendMessage(instance.getMessage("test-header").replace("%brand%",brand)
                .replace("%client%",ClientDetectorExtra.getApi().getBaseBrand(brand)));

        final List<RuleEngine.Match> matches=RuleEngine.test(st.rules,new RuleContext(brand,false,namespaces,mods,null),RuleEngine.Phase.MODS);
        if(matches.isEmpty()){
            s.sendMessage(instance.getRawMessage("test-result-ok"));
            return true;
        }

        boolean punished=false;
        for(final RuleEngine.Match m:matches){
            final boolean punish=m.rule().punish&&st.blacklistEnabled;
            punished|=punish;
            s.sendMessage(instance.getRawMessage("test-rule")
                    .replace("%rule%",m.rule().name)
                    .replace("%reason%",m.rule().reason)
                    .replace("%detail%",m.detail())
                    .replace("%verdict%",instance.getRawMessage("verdict-"+m.rule().verdict.name().toLowerCase(Locale.ROOT)))
                    .replace("%action%",instance.getRawMessage(punish?"test-punish":"test-alert")));
        }
        if(!punished)return true;
        if(st.observeOnly){
            s.sendMessage(instance.getRawMessage("test-result-observe"));
            return true;
        }

        final List<String> actions=new ArrayList<>();
        if(st.graduatedEnabled&&instance.getHistoryManager()!=null){
            for(final Integer step:st.graduatedSteps.keySet())
                actions.add(instance.getRawMessage("test-step").replace("%step%",String.valueOf(step))
                        .replace("%actions%",String.join(", ",st.graduatedSteps.get(step))));
        }else{
            actions.add(String.join(", ",st.actions));
        }
        s.sendMessage(instance.getRawMessage("test-result-actions"));
        for(final String line:actions)s.sendMessage("§7  • §f"+line);
        if(st.repeatEnabled){
            s.sendMessage(instance.getRawMessage("test-repeat")
                    .replace("%kicks%",String.valueOf(st.repeatKicks))
                    .replace("%minutes%",String.valueOf(st.repeatWithinMinutes))
                    .replace("%actions%",String.join(", ",st.repeatActions)));
        }
        return true;
    }
}
