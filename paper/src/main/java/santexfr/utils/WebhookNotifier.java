package santexfr.utils;

import santexfr.common.DiscordWebhook;
import santexfr.common.Sanitize;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.ClientDetectorExtra;
import santexfr.DetectorManager;
import santexfr.common.Settings;
import santexfr.internal.ModChannelListener;
import santexfr.internal.Verdicts;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Envoie les alertes Discord. Les champs des embeds sont choisis dans la config (webhooks.embed.fields.&lt;type&gt;),
 * le texte brut vient des fichiers de langue. Types : join, change, blacklist, unknown.
 */
public final class WebhookNotifier{
    private static final Map<String,Integer> DEFAULT_COLORS=Map.of(
            "join",0x55FFFF,"change",0xFFAA00,"blacklist",0xFF5555,"unknown",0xAA55FF);
    private static final Map<String,String> TEXT_KEYS=Map.of(
            "join","webhook-message","change","webhook-change","blacklist","webhook-blacklist","unknown","webhook-unknown");

    private WebhookNotifier(){}

    /**
     * @param p      joueur concerné (pour l'UUID, le client et les mods)
     * @param values valeurs propres à l'alerte : old, new, reason, strike, client...
     */
    public static void notify(@NotNull String type,@NotNull Player p,@NotNull Map<String,String> values){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        if(!inst.isWebhookEnabled())return;
        final Settings st=inst.getSettings();

        //Valeurs en partie fournies par le client (brand, mods) : aucune mention Discord possible
        final Map<String,String> all=new HashMap<>();
        values.forEach((k,v)->all.put(k,v==null?"":Sanitize.forDiscord(v)));
        all.putIfAbsent("player",p.getName());
        all.putIfAbsent("uuid",p.getUniqueId().toString());
        final String brand=DetectorManager.getBrandOf(p);
        all.putIfAbsent("client",Sanitize.forDiscord(brand!=null?brand:ClientDetectorExtra.getApi().getClientBrand(p)));
        all.putIfAbsent("bedrock",strip(inst.yesNo(ClientDetectorExtra.getApi().isBedrock(p))));
        final List<String> mods=ModChannelListener.getModsDisplay(p);
        all.putIfAbsent("mods",mods.isEmpty()?"-":Sanitize.forDiscord(String.join(", ",mods)));
        all.putIfAbsent("mods-count",String.valueOf(mods.size()));
        all.putIfAbsent("verdict",strip(Verdicts.display(p)));

        final String mention=st.webhookMentionOn.contains(type)?st.webhookMention:"";

        if(inst.isWebhookEmbed()){
            final Map<String,String> fields=new LinkedHashMap<>();
            for(final String field:st.embedFields.getOrDefault(type,List.of("player","client"))){
                final String value=all.get(field);
                if(value==null||value.isEmpty()||(field.equals("strike")&&value.equals("0")))continue;
                fields.put(strip(inst.getRawMessage("webhook-field-"+field)),value);
            }
            DiscordWebhook.sendEmbed(inst.getWebhookUrl(),mention,
                    strip(inst.getRawMessage("webhook-embed-"+type+"-title")).replace("%player%",p.getName()),
                    inst.getEmbedColor(type,DEFAULT_COLORS.getOrDefault(type,0x55FFFF)),p.getName(),fields);
        }else{
            String text=inst.getRawMessage(TEXT_KEYS.getOrDefault(type,"webhook-message"))
                    .replace("%player%",all.get("player"))
                    .replace("%uuid%",all.get("uuid"))
                    //Pour la blacklist, %brand% désigne ce qui a déclenché l'alerte (client ou mods)
                    .replace("%brand%",type.equals("blacklist")?all.getOrDefault("reason",""):all.get("client"))
                    .replace("%is_bedrock%",all.get("bedrock"))
                    .replace("%mods%",all.get("mods"))
                    .replace("%mods_count%",all.get("mods-count"))
                    .replace("%old%",all.getOrDefault("old",""))
                    .replace("%new%",all.getOrDefault("new",""))
                    .replace("%reason%",all.getOrDefault("reason",""))
                    .replace("%strike%",all.getOrDefault("strike",""));
            DiscordWebhook.send(inst.getWebhookUrl(),mention.isEmpty()?text:mention+" "+text);
        }
    }

    private static @NotNull String strip(@Nullable String legacy){
        return legacy==null?"":legacy.replaceAll("§.","");
    }
}
