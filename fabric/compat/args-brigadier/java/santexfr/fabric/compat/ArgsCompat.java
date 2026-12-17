package santexfr.fabric.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

/** Arguments de commande texte pour Minecraft 26.1 à 26.3 (types Brigadier). */
public final class ArgsCompat{
    private ArgsCompat(){}

    public static @NotNull ArgumentType<String> word(){
        return StringArgumentType.word();
    }

    public static @NotNull ArgumentType<String> greedyString(){
        return StringArgumentType.greedyString();
    }

    public static @NotNull String getString(@NotNull CommandContext<?> ctx,@NotNull String name){
        return StringArgumentType.getString(ctx,name);
    }
    /** Ajoute des suggestions de complétion (refusées par Minecraft 26.4+, autorisées ici). */
    public static <S> RequiredArgumentBuilder<S,String> suggest(@NotNull RequiredArgumentBuilder<S,String> builder,@NotNull SuggestionProvider<S> provider){
        return builder.suggests(provider);
    }
}
