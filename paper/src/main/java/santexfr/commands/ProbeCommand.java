package santexfr.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.internal.SignProbe;

import java.util.List;

/** /cdetect probe <joueur> : lance la sonde par panneau à la demande et affiche le résultat. */
public final class ProbeCommand implements SubCommand{
    @Override
    public @NotNull List<String> names(){
        return List.of("probe");
    }

    @Override
    public boolean execute(@NotNull CommandSender s,@NotNull String label,@NotNull String[] args){
        final ClientDetectorExtra instance=ClientDetectorExtra.getInstance();
        if(args.length<2)return false;
        final SignProbe probe=SignProbe.get();
        if(probe==null||instance.getSettings().signProbeKeys.isEmpty()){
            s.sendMessage(instance.getMessage("probe-unavailable"));
            return true;
        }
        final Player target=Bukkit.getPlayer(args[1]);
        if(target==null){
            s.sendMessage(instance.getMessage("player-not-found"));
            return true;
        }
        s.sendMessage(instance.getMessage("probe-started").replace("%player%",target.getName()));
        ClientDetectorExtra.getServerImplementation().entity(target).run(()->probe.start(target,s,false));
        return true;
    }
}
