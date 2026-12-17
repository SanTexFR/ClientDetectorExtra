package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Nettoyage des textes envoyés par le client (brand, canaux), qui ne doivent jamais être pris pour argent comptant. */
public final class Sanitize{
    private static final Pattern CHANNEL=Pattern.compile("[A-Za-z0-9_.\\-]+([:|][A-Za-z0-9_.\\-/|]+)?");

    private Sanitize(){}

    /**
     * Décode le contenu du paquet minecraft:brand : une chaîne précédée de sa longueur (VarInt),
     * puis retire les caractères non imprimables.
     */
    public static @NotNull String brandPayload(byte[] data){
        int length=0,shift=0,i=0;
        while(i<data.length&&i<5){
            final byte b=data[i++];
            length|=(b&0x7F)<<shift;
            if((b&0x80)==0)break;
            shift+=7;
        }
        final String raw=(length>=0&&i+length<=data.length)
                ?new String(data,i,length,StandardCharsets.UTF_8)
                :new String(data,StandardCharsets.UTF_8);
        return brand(raw);
    }

    /** Brand nettoyé : caractères imprimables seulement, 128 caractères au plus. */
    public static @NotNull String brand(String brand){
        if(brand==null)return "";
        final String clean=brand.replaceAll("[^\\x20-\\x7E]","").trim();
        return clean.length()>128?clean.substring(0,128):clean;
    }

    /**
     * Valeur insérée dans une commande console (ex : %brand% dans "COMMAND:" ou une commande de ban) :
     * un brand forgé par le joueur ne doit pas pouvoir ajouter d'arguments ou d'options.
     */
    public static @NotNull String forCommand(@NotNull String value){
        return value.replaceAll("[^A-Za-z0-9._:,+-]","_");
    }

    /** Échappe un texte du joueur avant de l'insérer dans un message MiniMessage (pas de balises injectées). */
    public static @NotNull String forMiniMessage(@NotNull String value){
        return value.replace("\\","\\\\").replace("<","\\<");
    }

    /**
     * Espace de noms d'un canal déclaré par le client ("fabric:registry/sync" -> "fabric", "WDL|INIT" -> "wdl"),
     * ou null si le nom est invalide (vide, trop long, caractères interdits) : un nom forgé ne doit pas compter comme un mod.
     */
    public static @Nullable String channelNamespace(@Nullable String channel){
        if(channel==null)return null;
        final String c=channel.trim();
        if(c.isEmpty()||c.length()>128||!CHANNEL.matcher(c).matches())return null;
        int end=c.indexOf(':');
        if(end<0)end=c.indexOf('|');
        final String ns=(end<0?c:c.substring(0,end)).toLowerCase(Locale.ROOT);
        return ns.isEmpty()?null:ns;
    }

    /** Empêche un texte du joueur de mentionner tout le monde sur Discord (@everyone, @here, <@id>). */
    public static @NotNull String forDiscord(@NotNull String value){
        return value.replace("@","@\u200B");
    }
}
