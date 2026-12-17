package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.common.WhyView;

import java.util.List;

/** /cdetect why <joueur> : brand, canaux, mods, sonde, verdict, score et règles déclenchées. */
public final class WhyCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("why");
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
        instance.sendLines(s,WhyView.why(instance.miniMessages(),target.getUniqueId(),target.getName(),DetectorManager.context(target)));
        return true;
    }
}
