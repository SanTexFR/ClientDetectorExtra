package santexfr.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import org.jetbrains.annotations.NotNull;
import santexfr.common.Settings;
import santexfr.common.VerdictStore;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** /cdetectv : info, list, mods, test, alerts, reload (sur le proxy). */
public final class VelocityCommand implements SimpleCommand{
    private static final List<String> SUBS=List.of("info","list","mods","test","alerts","reload");
    private static final Set<UUID> alertsOff=ConcurrentHashMap.newKeySet();

    private final ClientDetectorVelocity plugin;

    VelocityCommand(@NotNull ClientDetectorVelocity plugin){
        this.plugin=plugin;
    }

    /** true si l'admin a coupé ses alertes avec /cdetectv alerts (jusqu'au redémarrage du proxy). */
    static boolean alertsDisabled(@NotNull UUID player){
        return alertsOff.contains(player);
    }

    @Override
    public boolean hasPermission(Invocation invocation){
        return invocation.source().hasPermission(plugin.adminPermission());
    }

    @Override
    public void execute(Invocation invocation){
        final CommandSource s=invocation.source();
        final String[] args=invocation.arguments();
        final VelocityMessages m=plugin.messages();
        final String sub=args.length>0?args[0].toLowerCase(Locale.ROOT):"";

        switch(sub){
            case "info"->{
                if(args.length<2)break;
                final Optional<Player> target=plugin.proxy().getPlayer(args[1]);
                if(target.isEmpty()){
                    s.sendMessage(m.get("player-not-found",true));
                    return;
                }
                final Player p=target.get();
                final VelocityDetector d=plugin.detector();
                s.sendMessage(m.get("player-check",true,"%target%",p.getUsername(),"%brand%",d.brand(p),
                        "%is_bedrock%",m.plain(d.isBedrock(p)?"bool-yes":"bool-no")));
                final List<String> reasons=VerdictStore.reasons(p.getUniqueId());
                s.sendMessage(m.get("verdict-line",false,"%reasons%",reasons.isEmpty()?"-":String.join(", ",reasons))
                        .replaceText(b->b.matchLiteral("%verdict%").replacement(
                                m.get("verdict-"+VerdictStore.get(p.getUniqueId()).name().toLowerCase(Locale.ROOT),false))));
                return;
            }
            case "list"->{
                if(args.length<2)break;
                final String query=String.join(" ",Arrays.copyOfRange(args,1,args.length)).toLowerCase(Locale.ROOT);
                final List<String> names=new ArrayList<>();
                for(final Player p:plugin.proxy().getAllPlayers()){
                    final boolean bedrock=query.equals("bedrock")&&plugin.detector().isBedrock(p);
                    if(bedrock||plugin.detector().brand(p).toLowerCase(Locale.ROOT).contains(query))names.add(p.getUsername());
                }
                if(names.isEmpty())s.sendMessage(m.get("list-empty",true,"%brand%",query));
                else s.sendMessage(m.get("list-result",true,"%brand%",query,"%count%",String.valueOf(names.size()),"%players%",String.join(", ",names)));
                return;
            }
            case "mods"->{
                if(args.length<2)break;
                final Optional<Player> target=plugin.proxy().getPlayer(args[1]);
                if(target.isEmpty()){
                    s.sendMessage(m.get("player-not-found",true));
                    return;
                }
                final List<String> mods=plugin.detector().modsDisplay(target.get());
                if(mods.isEmpty())s.sendMessage(m.get("mods-empty",true,"%player%",target.get().getUsername()));
                else s.sendMessage(m.get("mods-result",true,"%player%",target.get().getUsername(),"%count%",String.valueOf(mods.size()),"%mods%",String.join(", ",mods)));
                return;
            }
            case "test"->{
                if(args.length<2)break;
                test(s,args);
                return;
            }
            case "alerts"->{
                if(!(s instanceof Player p)){
                    s.sendMessage(m.get("player-only",true));
                    return;
                }
                final boolean wasOff=alertsOff.remove(p.getUniqueId());
                if(!wasOff)alertsOff.add(p.getUniqueId());
                s.sendMessage(m.get(wasOff?"alerts-on":"alerts-off",true));
                return;
            }
            case "reload"->{
                plugin.reload();
                s.sendMessage(m.get("reload",true));
                return;
            }
            default->{}
        }
        s.sendMessage(m.format("<#55ffff>--- ClientDetectorExtra (Velocity) ---"));
        for(final String line:List.of("info <player>","list <client>","mods <player>","test <brand> [mods...]","alerts","reload"))
            s.sendMessage(m.format("<#ffffff>/cdetectv "+line.replace("<","\\<")));
    }

    private void test(@NotNull CommandSource s,@NotNull String[] args){
        final VelocityMessages m=plugin.messages();
        final Settings st=plugin.settings();
        final String brand=args[1];
        final List<String> mods=args.length>2?Arrays.asList(Arrays.copyOfRange(args,2,args.length)):List.of();
        final Set<String> ns=new HashSet<>();
        for(final String mod:mods)ns.add(mod.toLowerCase(Locale.ROOT));

        s.sendMessage(m.get("test-header",true,"%brand%",brand,"%client%",plugin.baseBrand(brand)));
        final List<RuleEngine.Match> matches=RuleEngine.test(st.rules,new RuleContext(brand,false,ns,mods,null),RuleEngine.Phase.MODS);
        if(matches.isEmpty()){
            s.sendMessage(m.get("test-result-ok",false));
            return;
        }
        for(final RuleEngine.Match match:matches){
            final boolean punish=match.rule().punish&&st.blacklistEnabled;
            s.sendMessage(m.get("test-rule",false,"%rule%",match.rule().name,"%reason%",match.rule().reason,"%detail%",match.detail(),
                    "%verdict%",m.plain("verdict-"+match.rule().verdict.name().toLowerCase(Locale.ROOT)),
                    "%action%",m.plain(punish?"test-punish":"test-alert")));
        }
    }

    @Override
    public List<String> suggest(Invocation invocation){
        final String[] args=invocation.arguments();
        if(args.length<=1){
            final String prefix=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
            return SUBS.stream().filter(x->x.startsWith(prefix)).toList();
        }
        if(args.length==2&&List.of("info","mods").contains(args[0].toLowerCase(Locale.ROOT))){
            final String prefix=args[1].toLowerCase(Locale.ROOT);
            return plugin.proxy().getAllPlayers().stream().map(Player::getUsername).filter(n->n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }
}
