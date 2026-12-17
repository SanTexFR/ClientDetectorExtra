package santexfr.utils;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import santexfr.common.rules.RuleMigration;
import santexfr.internal.BukkitConfigSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/**
 * Convertit une config 1.4.0 en règles 1.5.0, une seule fois, avant la mise à jour automatique de la config.
 * L'ancien fichier est sauvegardé dans config.pre-rules.yml.
 */
public final class RuleMigrator{
    private RuleMigrator(){}

    public static void migrate(@NotNull JavaPlugin plugin){
        final File file=new File(plugin.getDataFolder(),"config.yml");
        if(!file.exists())return;
        try{
            final YamlConfiguration user=YamlConfiguration.loadConfiguration(file);
            final BukkitConfigSource source=new BukkitConfigSource(user);
            if(!RuleMigration.needed(source,user.contains("rules")))return;

            Files.copy(file.toPath(),new File(plugin.getDataFolder(),"config.pre-rules.yml").toPath(),StandardCopyOption.REPLACE_EXISTING);
            final List<Map<String,Object>> rules=RuleMigration.convert(source);
            user.set("rules",rules);
            for(final String key:RuleMigration.LEGACY_KEYS)user.set(key,null);
            user.save(file);
            plugin.getLogger().info("Config convertie au système de règles : "+rules.size()+" règle(s) créée(s) à partir de ta config. Ancienne version : config.pre-rules.yml");
        }catch(Exception e){
            plugin.getLogger().warning("Impossible de convertir la config en règles : "+e.getMessage());
        }
    }
}
