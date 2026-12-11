package santexfr.api;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

@SuppressWarnings({"unused","UnusedReturnValue"})
public interface ClientDetectorAPI{
    boolean isBedrock(@NotNull Player p);

    @NotNull String getClientBrand(@NotNull Player p);

    @NotNull String getBaseBrand(@NotNull String rawBrand);

    @NotNull List< @NotNull Player>getPlayersByClientBrand(@NotNull String brand);

    @NotNull Set<@NotNull String>getActiveClientBrands();

    @NotNull Map<@NotNull String,@NotNull Integer>getGlobalStats();

    /** Mods détectés d'un joueur (espaces de noms des canaux enregistrés, hors liste ignorée). */
    @NotNull List<@NotNull String>getMods(@NotNull Player p);

    /** true si l'historique (SQLite/MySQL) est activé et connecté. */
    boolean isHistoryEnabled();

    /** Historique des clients d'un joueur, du plus récent au plus ancien. Liste vide si l'historique est désactivé. */
    @NotNull CompletableFuture<@NotNull List<@NotNull HistoryEntry>>getHistory(@NotNull String playerName,int limit);
}