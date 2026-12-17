package santexfr.commands;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Une sous-commande de /clientdetector. */
public interface SubCommand{
    /** Nom et alias de la sous-commande (en minuscules). */
    @NotNull List<String> names();

    /**
     * @param args arguments complets, args[0] étant le nom de la sous-commande
     * @return false pour afficher l'aide (arguments manquants)
     */
    boolean execute(@NotNull CommandSender sender,@NotNull String label,@NotNull String[] args);
}
