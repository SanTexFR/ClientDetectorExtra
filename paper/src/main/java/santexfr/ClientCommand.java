package santexfr;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.commands.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Point d'entrée de /clientdetector : vérifie la permission puis délègue à la sous-commande. */
@SuppressWarnings({"unused","UnusedReturnValue"})
public class ClientCommand implements CommandExecutor{
    private final Map<String,SubCommand> commands=new HashMap<>();

    public ClientCommand(){
        for(final SubCommand sub:List.of(new InfoCommand(),new LookupCommand(),new ListCommand(),new ModsCommand(),
                new HistoryCommand(),new GuiCommand(),new StatsCommand(),new AlertsCommand(),new ExportCommand(),
                new StrikesCommand(),new TestCommand(),new ProbeCommand(),new WhyCommand(),new DumpCommand(),new ReloadCommand())){
            for(final String name:sub.names())commands.put(name,sub);
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender s,@NotNull Command command,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();

        if(!s.hasPermission(instance.getAdminPermission())){
            s.sendMessage(instance.getMessage("no-permission"));
            return true;
        }

        final SubCommand sub=args.length>0?commands.get(args[0].toLowerCase()):null;
        if(sub!=null&&sub.execute(s,label,args))return true;

        for(final String line:instance.getMessageList("help"))s.sendMessage(line.replace("%label%",label));
        return true;
    }
}
