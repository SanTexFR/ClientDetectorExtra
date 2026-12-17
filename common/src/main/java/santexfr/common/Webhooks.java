package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Alertes Discord indépendantes de la plateforme. L'appelant fournit toutes les valeurs (player, uuid, client,
 * bedrock, mods, mods-count, verdict, old, new, reason, strike) et un accès aux messages en texte brut.
 * Types : join, change, blacklist, unknown.
 */
public final class Webhooks{
    private static final Map<String,Integer> DEFAULT_COLORS=Map.of(
            "join",0x55FFFF,"change",0xFFAA00,"blacklist",0xFF5555,"unknown",0xAA55FF);
    private static final Map<String,String> TEXT_KEYS=Map.of(
            "join","webhook-message","change","webhook-change","blacklist","webhook-blacklist","unknown","webhook-unknown");

    private Webhooks(){}

    /**
     * @param url      URL du webhook (rien n'est envoyé si vide)
     * @param embed    embed ou texte brut
     * @param colors   couleur configurée par type (#RRGGBB), peut être vide
     * @param messages clé de langue -> texte brut sans couleurs
     */
    public static void send(@NotNull String url,boolean embed,@NotNull String type,@NotNull Map<String,String> values,
                            @NotNull Map<String,String> colors,@NotNull Function<String,String> messages){
        if(url.isEmpty())return;
        final Settings st=Platform.get().settings();
        //Les valeurs viennent en partie du client (brand, mods) : pas de mention Discord possible
        final Map<String,String> safe=new LinkedHashMap<>();
        for(final Map.Entry<String,String> e:values.entrySet())safe.put(e.getKey(),e.getValue()==null?"":Sanitize.forDiscord(e.getValue()));
        values=safe;
        final String player=values.getOrDefault("player","?");
        final String mention=st.webhookMentionOn.contains(type)?st.webhookMention:"";

        if(embed){
            final Map<String,String> fields=new LinkedHashMap<>();
            for(final String field:st.embedFields.getOrDefault(type,List.of("player","client"))){
                final String value=values.get(field);
                if(value==null||value.isEmpty()||(field.equals("strike")&&value.equals("0")))continue;
                fields.put(messages.apply("webhook-field-"+field),value);
            }
            final int color=DiscordWebhook.color(colors.get(type),DEFAULT_COLORS.getOrDefault(type,0x55FFFF));
            DiscordWebhook.sendEmbed(url,mention,messages.apply("webhook-embed-"+type+"-title").replace("%player%",player),color,player,fields);
            return;
        }
        final String text=messages.apply(TEXT_KEYS.getOrDefault(type,"webhook-message"))
                .replace("%player%",player)
                .replace("%uuid%",values.getOrDefault("uuid",""))
                .replace("%brand%",type.equals("blacklist")?values.getOrDefault("reason",""):values.getOrDefault("client",""))
                .replace("%is_bedrock%",values.getOrDefault("bedrock",""))
                .replace("%mods%",values.getOrDefault("mods",""))
                .replace("%mods_count%",values.getOrDefault("mods-count",""))
                .replace("%old%",values.getOrDefault("old",""))
                .replace("%new%",values.getOrDefault("new",""))
                .replace("%reason%",values.getOrDefault("reason",""))
                .replace("%strike%",values.getOrDefault("strike",""));
        DiscordWebhook.send(url,mention.isEmpty()?text:mention+" "+text);
    }
}
