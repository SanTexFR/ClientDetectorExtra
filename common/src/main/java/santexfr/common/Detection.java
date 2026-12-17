package santexfr.common;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Règles de détection pures (sans plateforme) : blacklist/whitelist des clients et des mods. */
public final class Detection{
    private Detection(){}

    /** true si la valeur contient un des mots-clés (insensible à la casse). */
    public static boolean matchesAny(@NotNull String value,@NotNull List<String> keywords){
        final String lower=value.toLowerCase();
        for(final String keyword:keywords){
            if(!keyword.isEmpty()&&lower.contains(keyword.toLowerCase()))return true;
        }
        return false;
    }

    /** Vrai si la blacklist/whitelist des clients sanctionne ce brand (sans tenir compte du bypass). */
    public static boolean isBrandRestricted(@NotNull Settings st,@NotNull String brand){
        return st.whitelistMode?!matchesAny(brand,st.allowedBrands):matchesAny(brand,st.restrictedBrands);
    }

    /** Mods de la liste qui sont interdits. */
    public static @NotNull List<String> forbiddenMods(@NotNull Settings st,@NotNull List<String> mods){
        final List<String> found=new ArrayList<>();
        for(final String mod:mods){
            if(matchesAny(mod,st.restrictedMods))found.add(mod);
        }
        return found;
    }

    /** Mods "masqueurs" de la liste (OpSec, ExploitPreventer...). */
    public static @NotNull List<String> hiderMods(@NotNull Settings st,@NotNull List<String> mods){
        final List<String> found=new ArrayList<>();
        for(final String mod:mods){
            if(matchesAny(mod,st.hiderMods))found.add(mod);
        }
        return found;
    }
}
