package santexfr.internal;

import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;

import santexfr.common.Sanitize;
import santexfr.common.rules.RuleEngine;

public class BrandMessageListener implements PluginMessageListener {
    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte[] message) {
        if (!channel.equals("minecraft:brand")) return;

        // Récupère la chaîne et nettoie les caractères invisibles de longueur
        // Chaîne précédée de sa longueur (VarInt), nettoyée des caractères non imprimables
        String newBrand = Sanitize.brandPayload(message);

        ClientDetectorExtra.getInstance().debug("Brand reçu de " + player.getName() + " : \"" + newBrand + "\"");
        String cachedBrand = DetectorManager.getBrandOf(player);
        if (cachedBrand != null && cachedBrand.equals("Unknown")) {
            // Brand arrivé après la connexion : premier brand, pas un changement de client
            DetectorManager.updateBrand(player, newBrand);
            DetectorManager.evaluateRules(ClientDetectorExtra.getInstance(), player, RuleEngine.Phase.JOIN);
            return;
        }
        if (cachedBrand != null && !cachedBrand.equals(newBrand)) {
            DetectorManager.updateBrand(player, newBrand);

            DetectorManager.onClientChange(ClientDetectorExtra.getInstance(), player, cachedBrand, newBrand, true);
        }
    }
}