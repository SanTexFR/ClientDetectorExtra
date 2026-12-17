package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;

import java.util.*;

@SuppressWarnings({"unused","UnusedReturnValue"})
public final class ReloadCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("reload");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        instance.reloadAll();
        s.sendMessage(instance.getMessage("reload"));
        return true;
    }
}
