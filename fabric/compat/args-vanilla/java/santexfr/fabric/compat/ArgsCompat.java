package santexfr.fabric.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.arguments.StringArgument;
import org.jetbrains.annotations.NotNull;

/** Arguments de commande texte pour Minecraft 26.4+ (Minecraft refuse les types Brigadier bruts). */
public final class ArgsCompat{
    private ArgsCompat(){}

    public static @NotNull ArgumentType<String> word(){
        return StringArgument.word();
    }

    public static @NotNull ArgumentType<String> greedyString(){
        return StringArgument.greedyString();
    }

    public static @NotNull String getString(@NotNull CommandContext<?> ctx,@NotNull String name){
        return StringArgument.getString(ctx,name);
    }
    /** Minecraft 26.4+ refuse les suggestions personnalisées : l'argument reste sans complétion. */
    public static <S> RequiredArgumentBuilder<S,String> suggest(@NotNull RequiredArgumentBuilder<S,String> builder,@NotNull SuggestionProvider<S> provider){
        return builder;
    }
}
