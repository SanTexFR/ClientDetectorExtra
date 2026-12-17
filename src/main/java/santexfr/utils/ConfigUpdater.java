package santexfr.utils;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Ajoute à config.yml les options apparues dans une nouvelle version, avec leurs commentaires,
 * sans toucher aux valeurs déjà réglées. L'ancien fichier est sauvegardé dans config.old.yml.
 */
public final class ConfigUpdater{
    /** Sections dont le contenu appartient à l'utilisateur : s'il les a, elles sont gardées telles quelles. */
    private static final List<String> USER_SECTIONS=List.of("brand-aliases","blacklist.graduated.steps");

    private ConfigUpdater(){}

    public static void update(@NotNull JavaPlugin plugin){
        final File file=new File(plugin.getDataFolder(),"config.yml");
        final InputStream resource=plugin.getResource("config.yml");
        if(!file.exists()||resource==null)return;

        try{
            final YamlConfiguration user=YamlConfiguration.loadConfiguration(file);
            final YamlConfiguration def=YamlConfiguration.loadConfiguration(new InputStreamReader(resource,StandardCharsets.UTF_8));

            final List<String> missing=new ArrayList<>();
            for(final String key:def.getKeys(true)){
                if(def.isConfigurationSection(key))continue;
                final String owner=userSection(key);
                if(owner!=null&&user.isConfigurationSection(owner))continue;
                if(!user.contains(key))missing.add(key);
            }
            if(missing.isEmpty())return;

            Files.copy(file.toPath(),new File(plugin.getDataFolder(),"config.old.yml").toPath(),StandardCopyOption.REPLACE_EXISTING);

            //On part du fichier par défaut (et de ses commentaires), puis on remet toutes les valeurs de l'utilisateur
            for(final String owner:USER_SECTIONS){
                if(user.isConfigurationSection(owner))def.set(owner,null);
            }
            for(final String key:user.getKeys(true)){
                if(user.isConfigurationSection(key))continue;
                def.set(key,user.get(key));
            }
            def.save(file);
            plugin.getLogger().info("config.yml mis à jour : "+missing.size()+" nouvelle(s) option(s) ajoutée(s) "+missing+". Ancienne version : config.old.yml");
        }catch(Exception e){
            plugin.getLogger().warning("Impossible de mettre à jour config.yml : "+e.getMessage());
        }
    }

    private static String userSection(@NotNull String key){
        for(final String s:USER_SECTIONS)if(key.startsWith(s+"."))return s;
        return null;
    }
}
