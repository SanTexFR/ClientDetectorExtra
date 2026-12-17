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
    public static final String BAN="BAN";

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
