package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.internal.ModChannelListener;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class ModsCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("mods");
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
        final List<String> mods=ModChannelListener.getModsDisplay(target);
        if(mods.isEmpty())s.sendMessage(instance.getMessage("mods-empty").replace("%player%",target.getName()));
        else s.sendMessage(instance.getMessage("mods-result")
                .replace("%player%",target.getName())
                .replace("%count%",String.valueOf(mods.size()))
                .replace("%mods%",String.join("§7, §f",mods)));
        return true;
    }
}
