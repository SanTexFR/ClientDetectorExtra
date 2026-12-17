package santexfr.internal;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.ClientDetectorExtra;

/**
 * %clientdetector_brand%, %clientdetector_bedrock%, %clientdetector_mods%, %clientdetector_mods_count%,
 * %clientdetector_count_<client>%, %clientdetector_clients_count%
 */
public class ClientPlaceholders extends PlaceholderExpansion{
    private final ClientDetectorExtra plugin;

    public ClientPlaceholders(@NotNull ClientDetectorExtra plugin){
        this.plugin=plugin;
    }

    @Override public @NotNull String getIdentifier(){return "clientdetector";}
    @Override public @NotNull String getAuthor(){return "SantexFR";}
    @Override public @NotNull String getVersion(){return plugin.getPluginMeta().getVersion();}
    @Override public boolean persist(){return true;}

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer offline,@NotNull String params){
        final String lower=params.toLowerCase();
        if(lower.startsWith("count_")){
            final String query=lower.substring(6);
            int count=0;
            for(final Player p:plugin.getServer().getOnlinePlayers())
                if(ClientDetectorExtra.getApi().getClientBrand(p).toLowerCase().contains(query))count++;
            return String.valueOf(count);
        }
        if(lower.equals("clients_count"))return String.valueOf(ClientDetectorExtra.getApi().getActiveClientBrands().size());

        final Player p=offline==null?null:offline.getPlayer();
        if(p==null)return "";
        return switch(lower){
            case "brand"->ClientDetectorExtra.getApi().getClientBrand(p);
            case "bedrock"->plugin.yesNo(ClientDetectorExtra.getApi().isBedrock(p));
            case "mods"->String.join(", ",ModChannelListener.getModsDisplay(p));
            case "verdict"->Verdicts.display(p).replaceAll("§.","");
            case "mods_count"->String.valueOf(ModChannelListener.getMods(p).size());
            default->null;
        };
    }
}
