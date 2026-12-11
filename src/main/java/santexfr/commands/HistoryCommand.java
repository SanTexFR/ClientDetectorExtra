package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.api.HistoryEntry;
import santexfr.internal.HistoryManager;

import java.text.SimpleDateFormat;
import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class HistoryCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("history");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length<2)return false;
        final HistoryManager history=instance.getHistoryManager();
        if(history==null){
            s.sendMessage(instance.getMessage("history-disabled"));
            return true;
        }
        final String name=args[1];
        final int limit=instance.getSettings().historyMaxShown;
        ClientDetectorExtra.getServerImplementation().async().runNow(()->{
            final List<HistoryEntry> entries=history.getHistory(name,limit);
            final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
            final List<String> lines=new ArrayList<>();
            if(entries.isEmpty()){
                lines.add(instance.getMessage("history-empty"));
            }else{
                lines.add(instance.getMessage("history-header").replace("%player%",name));
                for(final HistoryEntry e:entries)
                    lines.add(instance.getRawMessage("history-line")
                            .replace("%date%",fmt.format(new Date(e.time())))
                            .replace("%brand%",e.brand())
                            .replace("%is_bedrock%",instance.yesNo(e.bedrock())));
            }
            lines.forEach(s::sendMessage);
        });
        return true;
    }
}
