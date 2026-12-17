package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class AlertsCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("alerts");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(!(s instanceof Player p)){
            s.sendMessage(instance.getMessage("player-only"));
            return true;
        }
        s.sendMessage(instance.getMessage(instance.toggleAlerts(p)?"alerts-on":"alerts-off"));
        return true;
    }
}
