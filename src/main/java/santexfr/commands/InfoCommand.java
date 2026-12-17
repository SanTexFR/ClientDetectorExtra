package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.internal.Verdicts;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class InfoCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("info","check");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length<2)return false;
        final Player target=Bukkit.getPlayer(args[1]);
        if(target==null){
            s.sendMessage(instance.getMessage("player-not-found"));
            return true;
        }
        s.sendMessage(instance.getPrefix()+instance.getRawMessage("player-check")
                .replace("%target%",target.getName())
                .replace("%brand%",ClientDetectorExtra.getApi().getClientBrand(target))
                .replace("%is_bedrock%",instance.yesNo(ClientDetectorExtra.getApi().isBedrock(target))));
        final List<String> reasons=Verdicts.reasons(target);
        s.sendMessage(instance.getRawMessage("verdict-line").replace("%verdict%",Verdicts.display(target))
                .replace("%reasons%",reasons.isEmpty()?"-":String.join(", ",reasons)));
        return true;
    }
}
