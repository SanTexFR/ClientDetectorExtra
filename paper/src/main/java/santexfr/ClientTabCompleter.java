package santexfr;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@SuppressWarnings({"unused","UnusedReturnValue"})
public class ClientTabCompleter implements TabCompleter{
    @Override
    public@Nullable List<@NotNull String>onTabComplete(@NotNull CommandSender s,@NotNull Command c,@NotNull String l,@NotNull String[]args){
        if(!s.hasPermission(ClientDetectorExtra.getInstance().getAdminPermission()))return Collections.emptyList();
        if(args.length==1)return filter(Arrays.asList("info","lookup","list","mods","history","export","strikes","test","probe","why","gui","stats","alerts","dump","reload"),args[0]);
        if(args.length==2){
            final String sub=args[0].toLowerCase();
            switch (sub) {
                case "info", "check", "mods", "history", "lookup", "strikes", "probe", "why" -> {
                    return null;
                }
                case "export" -> {
                    return filter(Arrays.asList("history", "stats"), args[1]);
                }
                case "stats" -> {
                    return filter(Arrays.asList("24h", "7d", "30d"), args[1]);
                }
                case "test" -> {
                    return filter(Arrays.asList("vanilla", "fabric", "forge", "lunarclient", "meteor-client"), args[1]);
                }
                case "list" -> {
                    final List<String> brands = new ArrayList<>(ClientDetectorExtra.getApi().getActiveClientBrands());
                    brands.add("bedrock");
                    return filter(brands, args[1]);
                }
            }
        }
        if(args.length==3&&args[0].equalsIgnoreCase("strikes"))return filter(List.of("reset"),args[2]);
        if(args.length==3&&args[0].equalsIgnoreCase("export"))return filter(Arrays.asList("24h","7d","30d"),args[2]);
        return Collections.emptyList();
    }

    private static @NotNull List<String> filter(@NotNull List<String> options,@NotNull String prefix){
        final String p=prefix.toLowerCase();
        return options.stream().filter(o->o.toLowerCase().startsWith(p)).collect(Collectors.toList());
    }
}