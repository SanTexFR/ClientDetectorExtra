package santexfr.internal;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.common.ConfigSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Config Bukkit (config.yml) vue par le code commun. */
public final class BukkitConfigSource implements ConfigSource{
    private final FileConfiguration config;

    public BukkitConfigSource(@NotNull FileConfiguration config){
        this.config=config;
    }

    @Override public boolean getBoolean(@NotNull String path,boolean def){return config.getBoolean(path,def);}
    @Override public int getInt(@NotNull String path,int def){return config.getInt(path,def);}
    @Override public @Nullable String getString(@NotNull String path,@Nullable String def){return config.getString(path,def);}
    @Override public @NotNull List<String> getStringList(@NotNull String path){return config.getStringList(path);}

    @Override public @NotNull List<Map<?,?>> getMapList(@NotNull String path){return config.getMapList(path);}

    @Override
    public @NotNull Set<String> getKeys(@NotNull String path){
        final ConfigurationSection section=config.getConfigurationSection(path);
        return section==null?Set.of():section.getKeys(false);
    }
}
