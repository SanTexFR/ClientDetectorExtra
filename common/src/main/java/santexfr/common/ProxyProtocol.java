package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;

/**
 * Messages échangés entre un serveur (Paper, Fabric) et le proxy Velocity sur le canal {@link #CHANNEL}.
 * Le proxy n'accepte ces messages que s'ils viennent d'un serveur, jamais d'un joueur.
 */
public final class ProxyProtocol{
    public static final String CHANNEL="clientdetector:main";
    /** Espace de noms du canal du plugin : déclaré par le proxy pour chaque joueur, ce n'est jamais un mod. */
    public static final String NAMESPACE="clientdetector";

    /**
     * true pour les canaux qui ne viennent pas d'un mod du joueur : Minecraft lui-même, notre propre canal, et ceux
     * que les proxys déclarent pour chaque joueur (bungeecord:main, velocity:*).
     */
    public static boolean isInternalNamespace(String namespace){
        return namespace.equals("minecraft")||namespace.equals(NAMESPACE)||namespace.equals("bungeecord")||namespace.equals("velocity");
    }
    /** Serveur -> proxy : appliquer un ban (valeur "7d:raison"). */
    public static final String BAN="BAN";
    /** Serveur -> proxy : alerte staff à diffuser sur tout le réseau (valeur : texte au format JSON Minecraft). */
    public static final String ALERT="ALERT";
    /** Proxy -> serveur : verdict du joueur (valeur "NIVEAU|raison1, raison2"), envoyé sur la connexion de ce joueur. */
    public static final String VERDICT="VERDICT";

    /** Message décodé : type, joueur visé, valeur (ex : "7d:raison" pour un ban). */
    public record Message(@NotNull String type,@NotNull String player,@NotNull String value){}

    private ProxyProtocol(){}

    public static byte[] encode(@NotNull Message m){
        try(ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes)){
            out.writeUTF(m.type());
            out.writeUTF(m.player());
            out.writeUTF(m.value());
            out.flush();
            return bytes.toByteArray();
        }catch(IOException e){
            throw new UncheckedIOException(e);
        }
    }

    public static @Nullable Message decode(byte[] data){
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(data))){
            return new Message(in.readUTF(),in.readUTF(),in.readUTF());
        }catch(IOException e){
            return null;
        }
    }
}
