package santexfr.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import santexfr.common.HistoryManager;
import santexfr.common.HistoryService;
import santexfr.common.HistoryViews;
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
                .then(Commands.literal("gui").executes(ctx->{
                    final ServerPlayer p=ctx.getSource().getPlayer();
                    if(p==null){
                        ctx.getSource().sendSystemMessage(plugin.messages().get("player-only",true));
                        return 0;
                    }
                    FabricMenu.openMain(p,0);
                    return 1;
                }))
                .then(Commands.literal("probe").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->probe(ctx,plugin))))
                .then(Commands.literal("history").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->history(ctx,plugin,"history",StringArgumentType.getString(ctx,"player"),""))))
                .then(Commands.literal("lookup").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->history(ctx,plugin,"lookup",StringArgumentType.getString(ctx,"player"),""))))
                .then(Commands.literal("strikes").then(Commands.argument("player",StringArgumentType.word()).suggests(players)
                        .executes(ctx->history(ctx,plugin,"strikes",StringArgumentType.getString(ctx,"player"),""))
                        .then(Commands.literal("reset").executes(ctx->history(ctx,plugin,"strikes",StringArgumentType.getString(ctx,"player"),"reset")))))
                .then(Commands.literal("stats").executes(ctx->history(ctx,plugin,"stats","",""))
                        .then(Commands.argument("duration",StringArgumentType.word())
                                .executes(ctx->history(ctx,plugin,"stats",StringArgumentType.getString(ctx,"duration"),""))))
                .then(Commands.literal("export").then(Commands.argument("what",StringArgumentType.word())
                        .suggests((ctx,b)->{b.suggest("history");b.suggest("stats");return b.buildFuture();})
                        .executes(ctx->history(ctx,plugin,"export",StringArgumentType.getString(ctx,"what"),""))
                        .then(Commands.argument("duration",StringArgumentType.word())
                                .executes(ctx->history(ctx,plugin,"export",StringArgumentType.getString(ctx,"what"),StringArgumentType.getString(ctx,"duration"))))))
                .then(Commands.literal("reload").executes(ctx->{
                    plugin.reload();
                    ctx.getSource().sendSystemMessage(plugin.messages().get("reload",true));
                    return 1;
                })));
    }

    private static int help(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        ctx.getSource().sendSystemMessage(m.format("<#55ffff>--- ClientDetectorExtra (Fabric) ---"));
        for(final String line:List.of("gui","probe <player>","info <player>","lookup <player>","list <client>","mods <player>","history <player>",
                "strikes <player> [reset]","stats [duration]","export <history|stats> [duration]","test <brand> [mods...]","alerts","reload"))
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

    /** history, lookup, strikes, stats, export (base de données lue hors du thread du serveur). */
    private static int history(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin,String sub,String arg,String extra){
        final FabricMessages m=plugin.messages();
        final CommandSourceStack source=ctx.getSource();
        final Map<String,Integer> online=new HashMap<>();
        for(final ServerPlayer p:source.getServer().getPlayerList().getPlayers())online.merge(plugin.baseBrand(FabricDetector.brand(p)),1,Integer::sum);
        if(sub.equals("stats")&&arg.isEmpty()){
            send(source,plugin,HistoryViews.stats(m,m.raw("prefix")+m.raw("stats-header"),online,source.getServer().getPlayerList().getPlayerCount()));
            return 1;
        }
        final HistoryManager history=HistoryService.get();
        if(history==null){
            source.sendSystemMessage(m.get("history-disabled",true));
            return 0;
        }
        final Settings st=plugin.settings();
        final boolean isOnline=source.getServer().getPlayerList().getPlayerByName(arg)!=null;
        plugin.runAsync(()->{
            final List<HistoryViews.Line> lines=switch(sub){
                case "history"->HistoryViews.history(history,m,arg,st.historyMaxShown);
                case "lookup"->HistoryViews.lookup(history,m,arg,isOnline);
                case "strikes"->HistoryViews.strikes(history,m,arg,extra.equals("reset"),st.historyMaxShown);
                case "stats"->{
                    final long ms=HistoryViews.parseDuration(arg);
                    yield ms<=0?List.of(new HistoryViews.Line(m.raw("prefix")+m.raw("stats-bad-duration")))
                            :HistoryViews.statsPeriod(history,m,plugin::baseBrand,arg,ms);
                }
                default->{
                    final String what=arg.toLowerCase(Locale.ROOT);
                    final long ms=extra.isEmpty()?0:HistoryViews.parseDuration(extra);
                    yield (!what.equals("history")&&!what.equals("stats"))||ms<0
                            ?List.of(new HistoryViews.Line(m.raw("prefix")+m.raw("stats-bad-duration")))
                            :List.of(HistoryViews.export(history,m,plugin.dataFolder(),what,ms,online,plugin::baseBrand));
                }
            };
            plugin.runSync(()->send(source,plugin,lines));
        });
        return 1;
    }

    private static void send(CommandSourceStack source,ClientDetectorFabric plugin,List<HistoryViews.Line> lines){
        for(final HistoryViews.Line line:lines)source.sendSystemMessage(plugin.messages().format(line.raw(),line.placeholders()));
    }

    private static int probe(CommandContext<CommandSourceStack> ctx,ClientDetectorFabric plugin){
        final FabricMessages m=plugin.messages();
        if(plugin.settings().signProbeKeys.isEmpty()){
            ctx.getSource().sendSystemMessage(m.get("probe-unavailable",true));
            return 0;
        }
        final ServerPlayer p=ctx.getSource().getServer().getPlayerList().getPlayerByName(StringArgumentType.getString(ctx,"player"));
        if(p==null){
            ctx.getSource().sendSystemMessage(m.get("player-not-found",true));
            return 0;
        }
        ctx.getSource().sendSystemMessage(m.get("probe-started",true,"%player%",p.getPlainTextName()));
        FabricSignProbe.start(p,ctx.getSource(),false);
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
