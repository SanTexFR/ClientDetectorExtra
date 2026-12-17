package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.ClientMenu;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class GuiCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("gui","menu");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(s instanceof Player p)ClientMenu.openMainMenu(p,0);
        else s.sendMessage(instance.getMessage("player-only"));
        return true;
    }
}
