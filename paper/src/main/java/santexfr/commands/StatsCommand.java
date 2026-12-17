package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.HistoryManager;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class StatsCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("stats");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length>1){
            final long duration=CommandUtils.parseDuration(args[1]);
            if(duration<=0){
                s.sendMessage(instance.getMessage("stats-bad-duration"));
                return true;
            }
            final HistoryManager history=instance.getHistoryManager();
            if(history==null){
                s.sendMessage(instance.getMessage("history-disabled"));
                return true;
            }
            final String period=args[1];
            ClientDetectorExtra.getServerImplementation().async().runNow(()->{
                final long since=System.currentTimeMillis()-duration;
                final Map<String,Integer> merged=new HashMap<>();
                history.getStatsSince(since).forEach((brand,count)->
                        merged.merge(ClientDetectorExtra.getApi().getBaseBrand(brand),count,Integer::sum));
                CommandUtils.sendStats(s,instance.getMessage("stats-header-period").replace("%period%",period),merged,history.getUniquePlayersSince(since));
            });
            return true;
        }
        CommandUtils.sendStats(s,instance.getMessage("stats-header"),ClientDetectorExtra.getApi().getGlobalStats(),Bukkit.getOnlinePlayers().size());
        return true;
    }
}
