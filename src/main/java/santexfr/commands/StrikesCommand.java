package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.internal.HistoryManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** /cdetect strikes <joueur> [reset] : voir ou effacer les infractions d'un joueur. */
public final class StrikesCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("strikes");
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
        final boolean reset=args.length>2&&args[2].equalsIgnoreCase("reset");

        ClientDetectorExtra.getServerImplementation().async().runNow(()->{
            final String uuid=history.findUuid(name);
            if(uuid==null){
                s.sendMessage(instance.getMessage("history-empty"));
                return;
            }
            if(reset){
                final int removed=history.resetStrikes(uuid);
                s.sendMessage(instance.getMessage("strikes-reset").replace("%player%",name).replace("%count%",String.valueOf(removed)));
                return;
            }
            final int total=history.countStrikes(uuid);
            if(total==0){
                s.sendMessage(instance.getMessage("strikes-none").replace("%player%",name));
                return;
            }
            s.sendMessage(instance.getMessage("strikes-header").replace("%player%",name).replace("%count%",String.valueOf(total)));
            final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
            for(final HistoryManager.Strike strike:history.getStrikes(uuid,instance.getSettings().historyMaxShown)){
                s.sendMessage(instance.getRawMessage("strikes-line")
                        .replace("%date%",fmt.format(new Date(strike.time())))
                        .replace("%reason%",strike.reason()));
            }
        });
        return true;
    }
}
