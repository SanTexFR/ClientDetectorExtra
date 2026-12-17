package santexfr.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import santexfr.common.Settings;
import santexfr.common.VerdictStore;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** /cdetect sur Fabric : info, list, mods, test, alerts, reload. */
final class FabricCommand{
    private static final Set<UUID> alertsOff=ConcurrentHashMap.newKeySet();

    private FabricCommand(){}

    static boolean alertsDisabled(@NotNull UUID player){
        return alertsOff.contains(player);
    }

    static void register(@NotNull CommandDispatcher<CommandSourceStack> dispatcher,@NotNull ClientDetectorFabric plugin){
        final SuggestionProvider<CommandSourceStack> players=(ctx,builder)->{
            for(final String name:ctx.getSource().getServer().getPlayerList().getPlayerNamesArray())builder.suggest(name);
            return builder.buildFuture();
        };
        dispatcher.register(Commands.literal("cdetect")
                .requires(source->FabricPermissions.has(source,plugin.adminPermission(),true))
                .executes(ctx->help(ctx,plugin))
                .then(Commands.literal("info").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->info(ctx,plugin))))
                .then(Commands.literal("list").then(Commands.argument("client",StringArgumentType.greedyString())
                        .executes(ctx->list(ctx,plugin))))
                .then(Commands.literal("mods").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->mods(ctx,plugin))))
                .then(Commands.literal("test").then(Commands.argument("args",StringArgumentType.greedyString())
                        .executes(ctx->test(ctx,plugin))))
                .then(Commands.literal("alerts").executes(ctx->alerts(ctx,plugin)))
                .then(Commands.literal("reload").executes(ctx->{
                    plugin.reload();
                    ctx.getSource().sendSystemMessage(plugin.messages().get("reload",true));
                    return 1;
                })));
    }

    private static int help(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        ctx.getSource().sendSystemMessage(m.format("<#55ffff>--- ClientDetectorExtra (Fabric) ---"));
        for(final String line:List.of("info <player>","list <client>","mods <player>","test <brand> [mods...]","alerts","reload"))
            ctx.getSource().sendSystemMessage(m.format("<#ffffff>/cdetect "+line.replace("<","\\<")));
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        final ServerPlayer p=ctx.getSource().getServer().getPlayerList().getPlayerByName(StringArgumentType.getString(ctx,"player"));
        if(p==null){
            ctx.getSource().sendSystemMessage(m.get("player-not-found",true));
            return 0;
        }
        ctx.getSource().sendSystemMessage(m.get("player-check",true,"%target%",p.getPlainTextName(),"%brand%",FabricDetector.brand(p),
                "%is_bedrock%",m.plain(FabricDetector.isBedrock(p)?"bool-yes":"bool-no")));
        final List<String> reasons=VerdictStore.reasons(p.getUUID());
        ctx.getSource().sendSystemMessage(m.get("verdict-line",false,
                "%verdict%",m.plain("verdict-"+VerdictStore.get(p.getUUID()).name().toLowerCase(Locale.ROOT)),
                "%reasons%",reasons.isEmpty()?"-":String.join(", ",reasons)));
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        final String query=StringArgumentType.getString(ctx,"client").toLowerCase(Locale.ROOT);
        final List<String> names=new ArrayList<>();
        for(final ServerPlayer p:ctx.getSource().getServer().getPlayerList().getPlayers()){
            final boolean bedrock=query.equals("bedrock")&&FabricDetector.isBedrock(p);
            if(bedrock||FabricDetector.brand(p).toLowerCase(Locale.ROOT).contains(query))names.add(p.getPlainTextName());
        }
        if(names.isEmpty())ctx.getSource().sendSystemMessage(m.get("list-empty",true,"%brand%",query));
        else ctx.getSource().sendSystemMessage(m.get("list-result",true,"%brand%",query,"%count%",String.valueOf(names.size()),"%players%",String.join(", ",names)));
        return 1;
    }

    private static int mods(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        final ServerPlayer p=ctx.getSource().getServer().getPlayerList().getPlayerByName(StringArgumentType.getString(ctx,"player"));
        if(p==null){
            ctx.getSource().sendSystemMessage(m.get("player-not-found",true));
            return 0;
        }
        final List<String> mods=FabricDetector.modsDisplay(p);
        if(mods.isEmpty())ctx.getSource().sendSystemMessage(m.get("mods-empty",true,"%player%",p.getPlainTextName()));
        else ctx.getSource().sendSystemMessage(m.get("mods-result",true,"%player%",p.getPlainTextName(),"%count%",String.valueOf(mods.size()),"%mods%",String.join(", ",mods)));
        return 1;
    }

    private static int test(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        final Settings st=plugin.settings();
        final String[] args=StringArgumentType.getString(ctx,"args").trim().split("\\s+");
        final String brand=args[0];
        final List<String> mods=args.length>1?Arrays.asList(Arrays.copyOfRange(args,1,args.length)):List.of();
        final Set<String> ns=new HashSet<>();
        for(final String mod:mods)ns.add(mod.toLowerCase(Locale.ROOT));

        ctx.getSource().sendSystemMessage(m.get("test-header",true,"%brand%",brand,"%client%",plugin.baseBrand(brand)));
        final List<RuleEngine.Match> matches=RuleEngine.test(st.rules,new RuleContext(brand,false,ns,mods,null),RuleEngine.Phase.MODS);
        if(matches.isEmpty()){
            ctx.getSource().sendSystemMessage(m.get("test-result-ok",false));
            return 1;
        }
        for(final RuleEngine.Match match:matches){
            final boolean punish=match.rule().punish&&st.blacklistEnabled;
            ctx.getSource().sendSystemMessage(m.get("test-rule",false,"%rule%",match.rule().name,"%reason%",match.rule().reason,
                    "%detail%",match.detail(),"%verdict%",m.plain("verdict-"+match.rule().verdict.name().toLowerCase(Locale.ROOT)),
                    "%action%",m.plain(punish?"test-punish":"test-alert")));
        }
        return 1;
    }

    private static int alerts(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        final ServerPlayer p=ctx.getSource().getPlayer();
        if(p==null){
            ctx.getSource().sendSystemMessage(m.get("player-only",true));
            return 0;
        }
        final boolean wasOff=alertsOff.remove(p.getUUID());
        if(!wasOff)alertsOff.add(p.getUUID());
        ctx.getSource().sendSystemMessage(m.get(wasOff?"alerts-on":"alerts-off",true));
        return 1;
    }
}
