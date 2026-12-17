package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * HTTPS du tableau de bord : keystore PKCS12 fourni dans la config, ou certificat auto-signé créé au premier
 * lancement avec l'outil keytool de Java (dashboard.p12 + mot de passe dans dashboard-tls.txt).
 * Le navigateur affiche un avertissement pour un certificat auto-signé : il suffit de l'accepter une fois.
 */
final class DashboardTls{
    private DashboardTls(){}

    /** Contexte TLS prêt à servir, ou null (erreur journalisée) : le tableau de bord ne démarre alors pas. */
    static @Nullable SSLContext context(@NotNull Settings st){
        final Platform platform=Platform.get();
        try{
            final File keystore;
            final char[] password;
            if(!st.dashboardKeystore.isEmpty()){
                keystore=resolve(st.dashboardKeystore);
                password=st.dashboardKeystorePassword.toCharArray();
                if(!keystore.isFile()){
                    platform.logger().warning("Tableau de bord : keystore introuvable ("+keystore+").");
                    return null;
                }
            }else{
                keystore=new File(platform.dataFolder(),"dashboard.p12");
                final File passFile=new File(platform.dataFolder(),"dashboard-tls.txt");
                if(!keystore.isFile()||!passFile.isFile()){
                    if(!generate(keystore,passFile))return null;
                }
                password=Files.readString(passFile.toPath(),StandardCharsets.UTF_8).trim().toCharArray();
            }
            final KeyStore ks=KeyStore.getInstance("PKCS12");
            try(InputStream in=Files.newInputStream(keystore.toPath())){
                ks.load(in,password);
            }
            final KeyManagerFactory kmf=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks,password);
            final SSLContext ssl=SSLContext.getInstance("TLS");
            ssl.init(kmf.getKeyManagers(),null,new SecureRandom());
            return ssl;
        }catch(IOException|GeneralSecurityException e){
            platform.logger().warning("Tableau de bord : HTTPS impossible ("+e.getMessage()+"). Vérifie dashboard.tls.");
            return null;
        }
    }

    private static @NotNull File resolve(@NotNull String path){
        final File f=new File(path);
        return f.isAbsolute()?f:new File(Platform.get().dataFolder(),path);
    }

    /** Crée un certificat auto-signé (10 ans) avec keytool ; false si keytool est absent ou échoue. */
    private static boolean generate(@NotNull File keystore,@NotNull File passFile)throws IOException{
        final Platform platform=Platform.get();
        final String exe=System.getProperty("os.name","").toLowerCase().contains("win")?"keytool.exe":"keytool";
        final File keytool=new File(System.getProperty("java.home"),"bin/"+exe);
        if(!keytool.isFile()){
            platform.logger().warning("Tableau de bord : keytool introuvable dans ce Java, impossible de créer le certificat. "
                    +"Fournis un keystore PKCS12 dans dashboard.tls.keystore.");
            return false;
        }
        final byte[] bytes=new byte[18];
        new SecureRandom().nextBytes(bytes);
        final String password=HexFormat.of().formatHex(bytes);
        Files.deleteIfExists(keystore.toPath());
        final Process process=new ProcessBuilder(List.of(keytool.getPath(),"-genkeypair","-alias","clientdetectorextra",
                "-keyalg","RSA","-keysize","2048","-validity","3650","-dname","CN=ClientDetectorExtra dashboard",
                "-ext","SAN=dns:localhost,ip:127.0.0.1","-storetype","PKCS12","-keystore",keystore.getPath(),
                "-storepass",password,"-keypass",password,"-noprompt"))
                .redirectErrorStream(true).start();
        final String output;
        try(InputStream in=process.getInputStream()){
            final boolean done=process.waitFor(60,TimeUnit.SECONDS);
            output=new String(in.readAllBytes(),StandardCharsets.UTF_8).trim();
            if(!done){
                process.destroyForcibly();
                platform.logger().warning("Tableau de bord : keytool ne répond pas.");
                return false;
            }
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return false;
        }
        if(process.exitValue()!=0||!keystore.isFile()){
            platform.logger().warning("Tableau de bord : keytool a échoué : "+output);
            return false;
        }
        Files.writeString(passFile.toPath(),password,StandardCharsets.UTF_8);
        platform.logger().info("Tableau de bord : certificat HTTPS auto-signé créé (dashboard.p12).");
        return true;
    }
}
