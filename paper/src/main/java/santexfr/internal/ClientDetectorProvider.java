package santexfr.internal;

import santexfr.common.HistoryManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.common.Sanitize;
import santexfr.api.ClientDetectorAPI;
import santexfr.api.HistoryEntry;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@SuppressWarnings({"unused","UnusedReturnValue"})
public class ClientDetectorProvider implements ClientDetectorAPI{
    //Floodgate via réflexion : pas de dépendance à la compilation, et ça marche aussi sans Floodgate
    private static Object floodgateApi;
    private static Method floodgateCheck;
    private static boolean floodgateResolved;

    private static synchronized void resolveFloodgate(){
        if(floodgateResolved)return;
        floodgateResolved=true;
        if(Bukkit.getPluginManager().getPlugin("floodgate")==null)return;
        try{
            final Class<?> c=Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            floodgateApi=c.getMethod("getInstance").invoke(null);
            floodgateCheck=c.getMethod("isFloodgatePlayer",UUID.class);
            ClientDetectorExtra.getInstance().getLogger().info("Floodgate détecté, utilisation de son API pour Bedrock.");
        }catch(Throwable t){
            floodgateApi=null;
            floodgateCheck=null;
        }
    }

    public boolean isBedrock(@NotNull Player p){
        resolveFloodgate();
        if(floodgateCheck!=null){
            try{
                return (boolean)floodgateCheck.invoke(floodgateApi,p.getUniqueId());
            }catch(Throwable ignored){}
        }
        return p.getUniqueId().getMostSignificantBits()==0;
    }

    public@NotNull String getClientBrand(@NotNull Player p){
        final String brand=Sanitize.brand(p.getClientBrandName());
        return brand.isEmpty()?"Unknown":brand;
    }

    public@NotNull List<@NotNull Player>getPlayersByClientBrand(@NotNull String brand){
        final Set<Player>players=DetectorManager.getClientCache().get(brand);
        return players==null?Collections.emptyList():new ArrayList<>(players);
    }

    public@NotNull Set<@NotNull String>getActiveClientBrands(){
        return DetectorManager.getClientCache().keySet();
    }

    public @NotNull String getBaseBrand(@NotNull String rawBrand) {
        final String lower = rawBrand.toLowerCase();
        for (Map.Entry<String, String> alias : ClientDetectorExtra.getInstance().getSettings().brandAliases.entrySet()) {
            if (lower.contains(alias.getKey())) return alias.getValue();
        }
        return rawBrand.split(":")[0];
    }

    public @NotNull Map<String, Integer> getGlobalStats() {
        Map<String, Integer> stats = new HashMap<>();
        for (final Player p : Bukkit.getOnlinePlayers()) {
            String raw = DetectorManager.getBrandOf(p);
            if (raw == null) raw = getClientBrand(p);
            String base = getBaseBrand(raw);
            stats.put(base, stats.getOrDefault(base, 0) + 1);
        }
        return stats;
    }

    public @NotNull List<String> getMods(@NotNull Player p){
        return ModChannelListener.getMods(p);
    }

    public boolean isHistoryEnabled(){
        return ClientDetectorExtra.getInstance().getHistoryManager()!=null;
    }

    public @NotNull CompletableFuture<List<HistoryEntry>> getHistory(@NotNull String playerName,int limit){
        final HistoryManager history=ClientDetectorExtra.getInstance().getHistoryManager();
        if(history==null)return CompletableFuture.completedFuture(Collections.emptyList());
        //Requête bloquante : sur le planificateur async du plugin, pas sur le pool commun de Java
        return CompletableFuture.supplyAsync(()->history.getHistory(playerName,limit),ClientDetectorExtra.getInstance()::runAsync);
    }
}
