package santexfr.fabric;

import eu.pb4.placeholders.api.PlaceholderResult;
import eu.pb4.placeholders.api.Placeholders;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import santexfr.common.VerdictStore;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * Placeholders pour Text Placeholder API (seulement si le mod est installé) :
 * %clientdetector:brand%, %clientdetector:bedrock%, %clientdetector:mods%, %clientdetector:mods_count%,
 * %clientdetector:verdict%, %clientdetector:count fabric%, %clientdetector:clients_count%
 */
final class FabricPlaceholders{
    private FabricPlaceholders(){}

    static void register(){
        player("brand",FabricDetector::brand);
        player("bedrock",p->ClientDetectorFabric.get().messages().plain(FabricDetector.isBedrock(p)?"bool-yes":"bool-no"));
        player("mods",p->String.join(", ",FabricDetector.modsDisplay(p)));
        player("mods_count",p->String.valueOf(FabricDetector.mods(p).size()));
        player("verdict",p->ClientDetectorFabric.get().messages().plain("verdict-"+VerdictStore.get(p.getUUID()).name().toLowerCase(Locale.ROOT)));

        Placeholders.registerServer(id("count"),(ctx,arg)->{
            final String query=arg==null?"":arg.toLowerCase(Locale.ROOT);
            int count=0;
            for(final ServerPlayer p:ctx.server().getPlayerList().getPlayers())
                if(FabricDetector.brand(p).toLowerCase(Locale.ROOT).contains(query))count++;
            return PlaceholderResult.value(String.valueOf(count));
        });
        Placeholders.registerServer(id("clients_count"),(ctx,arg)->{
            final Set<String> clients=new HashSet<>();
            for(final ServerPlayer p:ctx.server().getPlayerList().getPlayers())clients.add(FabricDetector.brand(p));
            return PlaceholderResult.value(String.valueOf(clients.size()));
        });
    }

    private static void player(@NotNull String name,@NotNull Function<ServerPlayer,String> value){
        Placeholders.registerServer(id(name),(ctx,arg)->{
            final ServerPlayer p=ctx.serverPlayer();
            return p==null?PlaceholderResult.invalid("No player"):PlaceholderResult.value(value.apply(p));
        });
    }

    private static @NotNull Identifier id(@NotNull String path){
        return Identifier.fromNamespaceAndPath("clientdetector",path);
    }
}
