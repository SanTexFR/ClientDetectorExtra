package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lecture de la configuration, indépendante du format de config de chaque plateforme. */
public interface ConfigSource{
    boolean getBoolean(@NotNull String path,boolean def);

    int getInt(@NotNull String path,int def);

    @Nullable String getString(@NotNull String path,@Nullable String def);

    /** Liste de textes, vide si absente. */
    @NotNull List<String> getStringList(@NotNull String path);

    /** Liste de sections (ex : les règles), vide si absente. */
    @NotNull List<Map<?,?>> getMapList(@NotNull String path);

    /** Clés directes d'une section, vide si la section n'existe pas. */
    @NotNull Set<String> getKeys(@NotNull String path);
}
