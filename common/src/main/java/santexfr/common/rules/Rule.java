package santexfr.common.rules;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.common.VerdictStore;

import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Une règle de détection : des conditions (toutes doivent être vraies) et une conséquence.
 * <pre>
 * - name: "cheat-clients"
 *   brand: ["meteor", "regex:^CB$"]      # le brand contient un mot-clé, ou correspond à la regex
 *   brand-not: ["vanilla"]               # le brand ne correspond à aucun motif (whitelist)
 *   channels-any: ["fabric*"]            # au moins un canal (namespace, joker *) présent
 *   channels-all: ["lunar", "apollo"]    # tous présents
 *   channels-none: ["lunar*"]            # aucun présent
 *   no-channels: true                    # aucun canal du tout
 *   mods: ["xray", "freecam"]            # mods détectés (canaux + sonde) contenant un mot-clé
 *   probe: detected | protected | clean  # résultat de la sonde par panneau
 *   bedrock: true | false
 *   verdict: clean | protected | suspect | cheat
 *   punish: true                         # applique les actions de la blacklist
 *   alert: true                          # prévient le staff
 *   reason: "Client de triche"
 * </pre>
 */
public final class Rule{
    public enum Probe{DETECTED,PROTECTED,CLEAN}

    public final String name;
    public final boolean enabled;
    public final List<String> brand;
    public final List<String> brandNot;
    public final List<String> channelsAny;
    public final List<String> channelsAll;
    public final List<String> channelsNone;
    public final @Nullable Boolean noChannels;
    public final List<String> mods;
    public final @Nullable Probe probe;
    public final @Nullable Boolean bedrock;
    public final VerdictStore.Level verdict;
    public final boolean punish;
    public final boolean alert;
    public final String reason;

    private final List<Matcher> brandMatchers;
    private final List<Matcher> brandNotMatchers;
    private final List<Pattern> anyGlobs,allGlobs,noneGlobs;

    /** Motif de brand : "regex:..." (regex complète) ou mot-clé contenu, insensible à la casse. */
    private record Matcher(@Nullable Pattern regex,@NotNull String keyword){
        boolean matches(@NotNull String value){
            return regex!=null?regex.matcher(value).matches():value.toLowerCase().contains(keyword);
        }
    }

    private Rule(@NotNull Map<?,?> map){
        name=str(map.get("name"),"rule");
        enabled=bool(map.get("enabled"),true);
        brand=list(map.get("brand"));
        brandNot=list(map.get("brand-not"));
        channelsAny=lower(list(map.get("channels-any")));
        channelsAll=lower(list(map.get("channels-all")));
        channelsNone=lower(list(map.get("channels-none")));
        noChannels=map.containsKey("no-channels")?bool(map.get("no-channels"),false):null;
        mods=lower(list(map.get("mods")));
        probe=enumValue(Probe.class,map.get("probe"));
        bedrock=map.containsKey("bedrock")?bool(map.get("bedrock"),false):null;
        final VerdictStore.Level level=enumValue(VerdictStore.Level.class,map.get("verdict"));
        verdict=level==null?VerdictStore.Level.SUSPECT:level;
        punish=bool(map.get("punish"),false);
        alert=bool(map.get("alert"),true);
        reason=str(map.get("reason"),name);

        brandMatchers=matchers(brand);
        brandNotMatchers=matchers(brandNot);
        //Un motif invalide (regex mal écrite, texte vide) ne doit jamais faire correspondre la règle à tout le monde
        if(brandMatchers.size()!=brand.size()||brandNotMatchers.size()!=brandNot.size())
            throw new IllegalArgumentException("motif de brand invalide dans la règle "+name);
        if(mods.stream().anyMatch(String::isEmpty))throw new IllegalArgumentException("mod vide dans la règle "+name);
        anyGlobs=globs(channelsAny);
        allGlobs=globs(channelsAll);
        noneGlobs=globs(channelsNone);
    }

    /** Lit une règle depuis la config ; null si elle est invalide. */
    public static @Nullable Rule parse(@NotNull Map<?,?> map){
        try{
            return new Rule(map);
        }catch(RuntimeException e){
            return null;
        }
    }

    /** La règle a besoin de connaître les canaux/mods du joueur. */
    public boolean needsMods(){
        return !channelsAny.isEmpty()||!channelsAll.isEmpty()||!channelsNone.isEmpty()||noChannels!=null||!mods.isEmpty();
    }

    /** La règle a besoin du résultat de la sonde par panneau. */
    public boolean needsProbe(){
        return probe!=null;
    }

    /**
     * Teste la règle.
     * @return le détail qui a déclenché la règle (mods trouvés, ou le brand), ou null si elle ne correspond pas
     */
    public @Nullable String match(@NotNull RuleContext ctx){
        final String b=ctx.brand().trim();
        if(!brandMatchers.isEmpty()&&brandMatchers.stream().noneMatch(m->m.matches(b)))return null;
        if(brandNotMatchers.stream().anyMatch(m->m.matches(b)))return null;
        if(bedrock!=null&&bedrock!=ctx.bedrock())return null;

        final Set<String> ns=ctx.namespaces();
        if(noChannels!=null&&noChannels!=ns.isEmpty())return null;
        if(!anyGlobs.isEmpty()&&anyGlobs.stream().noneMatch(g->anyMatch(g,ns)))return null;
        if(!allGlobs.stream().allMatch(g->anyMatch(g,ns)))return null;
        if(noneGlobs.stream().anyMatch(g->anyMatch(g,ns)))return null;

        if(probe!=null&&probe!=ctx.probe())return null;

        if(!mods.isEmpty()){
            final List<String> found=new ArrayList<>();
            for(final String mod:ctx.mods()){
                final String lower=mod.toLowerCase();
                if(mods.stream().anyMatch(lower::contains))found.add(mod);
            }
            if(found.isEmpty())return null;
            return String.join(", ",found);
        }
        if(!anyGlobs.isEmpty()){
            final List<String> found=new ArrayList<>();
            for(final String n:ns)if(anyGlobs.stream().anyMatch(g->g.matcher(n).matches()))found.add(n);
            return b+" + "+String.join(", ",found);
        }
        return b.isEmpty()?"(empty brand)":b;
    }

    private static boolean anyMatch(@NotNull Pattern glob,@NotNull Set<String> values){
        for(final String v:values)if(glob.matcher(v).matches())return true;
        return false;
    }

    private static List<Matcher> matchers(List<String> patterns){
        final List<Matcher> list=new ArrayList<>();
        for(final String p:patterns){
            if(p.regionMatches(true,0,"regex:",0,6)){
                try{
                    list.add(new Matcher(Pattern.compile(p.substring(6),Pattern.CASE_INSENSITIVE),""));
                }catch(PatternSyntaxException ignored){}
            }else if(!p.isEmpty()){
                list.add(new Matcher(null,p.toLowerCase()));
            }
        }
        return list;
    }

    /** "fabric*" -> regex ; le joker * remplace n'importe quelle suite de caractères. */
    private static List<Pattern> globs(List<String> patterns){
        final List<Pattern> list=new ArrayList<>();
        for(final String p:patterns){
            final StringBuilder sb=new StringBuilder();
            for(final String part:p.split("\\*",-1)){
                if(sb.length()>0)sb.append(".*");
                sb.append(Pattern.quote(part));
            }
            list.add(Pattern.compile(sb.toString()));
        }
        return list;
    }

    private static List<String> list(@Nullable Object o){
        if(o==null)return List.of();
        if(o instanceof Collection<?> c){
            final List<String> out=new ArrayList<>();
            for(final Object e:c)if(e!=null)out.add(String.valueOf(e).trim());
            return List.copyOf(out);
        }
        return List.of(String.valueOf(o).trim());
    }

    private static List<String> lower(List<String> in){
        return in.stream().map(s->s.toLowerCase(Locale.ROOT)).toList();
    }

    private static String str(@Nullable Object o,String def){
        return o==null?def:String.valueOf(o);
    }

    private static boolean bool(@Nullable Object o,boolean def){
        if(o instanceof Boolean b)return b;
        return o==null?def:Boolean.parseBoolean(String.valueOf(o));
    }

    private static <E extends Enum<E>> @Nullable E enumValue(Class<E> type,@Nullable Object o){
        if(o==null)return null;
        try{
            return Enum.valueOf(type,String.valueOf(o).trim().toUpperCase(Locale.ROOT));
        }catch(IllegalArgumentException e){
            return null;
        }
    }
}
