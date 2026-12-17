package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class ListCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("list");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length<2)return false;
        final String query=String.join(" ",Arrays.copyOfRange(args,1,args.length)).toLowerCase();
        final List<String> names=new ArrayList<>();
        for(final Player p:Bukkit.getOnlinePlayers()){
            final String brand=ClientDetectorExtra.getApi().getClientBrand(p);
            if(brand.toLowerCase().contains(query)||(query.equals("bedrock")&&ClientDetectorExtra.getApi().isBedrock(p)))
                names.add(p.getName());
        }
        if(names.isEmpty())s.sendMessage(instance.getMessage("list-empty").replace("%brand%",query));
        else s.sendMessage(instance.getMessage("list-result")
                .replace("%brand%",query)
                .replace("%count%",String.valueOf(names.size()))
                .replace("%players%",String.join("§7, §f",names)));
        return true;
    }
}
