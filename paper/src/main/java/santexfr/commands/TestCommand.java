package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.common.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * /cdetect test <brand> [mod1 mod2...] : simule un joueur pour voir ce que la blacklist ferait,
 * sans sanctionner personne. Le brand peut contenir des espaces s'il est entre guillemets.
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

        s.sendMessage(instance.getMessage("test-header").replace("%brand%",brand)
                .replace("%client%",ClientDetectorExtra.getApi().getBaseBrand(brand)));

        if(!st.blacklistEnabled){
            s.sendMessage(instance.getRawMessage("test-disabled"));
            return true;
        }

        final boolean brandRestricted=DetectorManager.isBrandRestricted(st,brand);
        s.sendMessage(instance.getRawMessage(brandRestricted?"test-brand-restricted":"test-brand-allowed")
                .replace("%mode%",st.whitelistMode?"whitelist":"blacklist"));

        final List<String> forbidden=DetectorManager.forbiddenMods(st,mods);
        if(!mods.isEmpty()){
            s.sendMessage(forbidden.isEmpty()
                    ?instance.getRawMessage("test-mods-allowed")
                    :instance.getRawMessage("test-mods-restricted").replace("%mods%",String.join(", ",forbidden)));
        }

        if(!brandRestricted&&forbidden.isEmpty()){
            s.sendMessage(instance.getRawMessage("test-result-ok"));
            return true;
        }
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
