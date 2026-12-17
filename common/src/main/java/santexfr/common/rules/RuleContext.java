package santexfr.common.rules;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Ce qu'on sait d'un joueur au moment d'évaluer les règles.
 * @param namespaces canaux enregistrés (espaces de noms en minuscules, sans "minecraft")
 * @param mods       mods détectés (canaux + sonde par panneau)
 * @param probe      résultat de la sonde, null si elle n'a pas (encore) tourné
 */
public record RuleContext(@NotNull String brand,boolean bedrock,@NotNull Set<String> namespaces,
                          @NotNull List<String> mods,@Nullable Rule.Probe probe){}
