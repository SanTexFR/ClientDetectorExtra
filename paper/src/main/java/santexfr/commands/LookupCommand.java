package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.common.HistoryManager;

import java.text.SimpleDateFormat;
import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class LookupCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("lookup");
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
        ClientDetectorExtra.getServerImplementation().async().runNow(()->{
            final HistoryManager.Lookup l=history.lookup(name);
            if(l==null){
                s.sendMessage(instance.getMessage("history-empty"));
                return;
            }
            final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
            final List<Map.Entry<String,Integer>> brands=new ArrayList<>(l.brands().entrySet());
            brands.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
            final List<String> parts=new ArrayList<>();
            for(final Map.Entry<String,Integer> b:brands)parts.add(b.getKey()+" §8(§a"+b.getValue()+"§8)§f");
            final Player online=Bukkit.getPlayerExact(name);
            for(final String line:instance.getMessageList("lookup")){
                s.sendMessage(line
                        .replace("%player%",name)
                        .replace("%status%",instance.getRawMessage(online!=null?"lookup-online":"lookup-offline"))
                        .replace("%last_brand%",l.lastBrand())
                        .replace("%is_bedrock%",instance.yesNo(l.lastBedrock()))
                        .replace("%joins%",String.valueOf(l.joins()))
                        .replace("%first_seen%",fmt.format(new Date(l.firstSeen())))
                        .replace("%last_seen%",fmt.format(new Date(l.lastSeen())))
                        .replace("%brands%",String.join("§7, §f",parts))
                        .replace("%violations%",String.valueOf(l.violations())));
            }
        });
        return true;
    }
}
